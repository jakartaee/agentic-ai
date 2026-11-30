/*****************************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v. 2.0 which is available at
 * https://www.eclipse.org/legal/epl-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0
 *****************************************************************************/
package ee.jakarta.tck.ai.agent;

import ee.jakarta.tck.ai.agent.framework.ConcurrencyCoordinator;
import ee.jakarta.tck.ai.agent.framework.TckPrompts;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.EmptyAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Concurrent workflows (specification section <em>Threading and
 * Concurrency</em>). Concurrent workflow executions remain isolated from one
 * another, both through a {@code @WorkflowScoped} agent, which gives each
 * workflow its own instance, and through an {@code @ApplicationScoped} agent,
 * whose one instance serves every workflow while each workflow keeps its own
 * context.
 *
 * <p>Several workflows are run by the {@link ConcurrencyCoordinator} and wait
 * for one another in their {@code @Trigger}, so they are all in progress
 * simultaneously, maximizing the chance that a thread-unsafe implementation
 * leaks state. What the tests check is deterministic. Regardless of
 * interleaving, every workflow must observe only its own marker, and the model
 * must echo each workflow's own turn and report a conversation holding only
 * that turn.
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class ConcurrencyTests {

    private static final int WORKFLOWS = 8;

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "concurrency.war")
                .addClasses(
                        Observation.class,
                        ConcurrentIsolationAgent.class,
                        ConcurrencyEvent.class,
                        SharedIsolationAgent.class,
                        SharedIsolationEvent.class,
                        SharedMarker.class,
                        SharedEcho.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ConcurrencyCoordinator coordinator;

    /**
     * What one workflow observed in its {@code @Outcome}.
     *
     * @param marker the marker read back from the workflow's state
     * @param echoed the model's response to the workflow's own turn
     * @param history the conversation the model reported afterwards
     */
    public record Observation(String marker, String echoed, String history) {}

    @Inject
    Event<ConcurrencyEvent> events;

    /**
     * Each concurrently fired event carries a unique {@code marker} used to
     * detect state leakage between overlapping workflow executions.
     *
     * @param marker a value unique to this workflow execution
     */
    public record ConcurrencyEvent(String marker) {}

    /**
     * The trigger stores the event's unique marker in an instance field and
     * then waits for the other workflows so every concurrent workflow's
     * instance is alive at the same time. If the implementation correctly gives
     * each workflow its own instance, the marker read back in {@code @Outcome}
     * always matches the marker the workflow was triggered with; a shared or
     * thread-unsafe instance would let one workflow overwrite another's field.
     * The action additionally sends the per-workflow marker to the injected
     * {@link LargeLanguageModel} and the outcome reads the conversation back,
     * so the echoed turn and the conversation history can be checked for
     * cross-workflow corruption.
     */
    @Agent
    @WorkflowScoped
    public static class ConcurrentIsolationAgent {

        @Inject
        LargeLanguageModel llm;

        @Inject
        ConcurrencyCoordinator coordinator;

        private String marker;
        private String echoed;

        @Trigger
        public void onEvent(@Observes ConcurrencyEvent event) {
            this.marker = event.marker();
            coordinator.awaitAll();
        }

        @Action
        public void queryModel(ConcurrencyEvent event) {
            echoed = llm.query("turn:{}", marker);
        }

        @Outcome
        public void finish(ConcurrencyEvent event) {
            coordinator.record(event.marker(), new Observation(marker, echoed, llm.query(TckPrompts.HISTORY)));
        }
    }

    /**
     * Concurrent {@code @WorkflowScoped} executions each observe only their own
     * workflow state.
     *
     * <p>Specification section {@code threading-and-concurrency}.
     */
    @Test
    public void workflowStateIsIsolatedAcrossConcurrentWorkflows() throws Exception {
        assertMarkersAreIsolated(runConcurrently(marker -> events.fire(new ConcurrencyEvent(marker))));
    }

    /**
     * Concurrent workflows drive the shared facade without corrupting each
     * other's turns. Each gets its own turn echoed back and a conversation
     * holding only that turn.
     *
     * <p>Specification section {@code llm-conversational-state}.
     */
    @Test
    public void llmCallsAreNotCorruptedAcrossConcurrentWorkflows() throws Exception {
        assertConversationsAreIsolated(runConcurrently(marker -> events.fire(new ConcurrencyEvent(marker))));
    }

    @Inject
    Event<SharedIsolationEvent> sharedEvents;

    /** @param marker a value unique to this workflow execution */
    public record SharedIsolationEvent(String marker) {}

    /**
     * @param value the marker the {@code @Trigger} returned for its workflow
     */
    public record SharedMarker(String value) {}

    /** @param value the model's response to the workflow's turn */
    public record SharedEcho(String value) {}

    /**
     * One instance serves every concurrent workflow, so the agent keeps no
     * state of its own. The trigger returns the workflow's marker and the
     * action returns the model's echo of it, and the outcome receives both as
     * parameters. Those values, and the conversation the model reports, must
     * come from the outcome's own workflow even though every workflow passes
     * through the same instance at the same time.
     */
    @Agent
    @ApplicationScoped
    public static class SharedIsolationAgent {

        @Inject
        LargeLanguageModel llm;

        @Inject
        ConcurrencyCoordinator coordinator;

        @Trigger
        public SharedMarker onEvent(@Observes SharedIsolationEvent event) {
            coordinator.awaitAll();
            return new SharedMarker(event.marker());
        }

        @Action
        public SharedEcho queryModel(SharedMarker marker) {
            return new SharedEcho(llm.query("turn:{}", marker.value()));
        }

        @Outcome
        public void finish(SharedIsolationEvent event, SharedMarker marker, SharedEcho echo) {
            coordinator.record(
                    event.marker(), new Observation(marker.value(), echo.value(), llm.query(TckPrompts.HISTORY)));
        }
    }

    /**
     * Concurrent workflows through one {@code @ApplicationScoped} agent
     * instance each receive only their own phase outputs.
     *
     * <p>Specification section {@code applicationscoped}.
     */
    @Test
    public void applicationScopedWorkflowStateIsIsolatedAcrossConcurrentWorkflows() throws Exception {
        assertMarkersAreIsolated(runConcurrently(marker -> sharedEvents.fire(new SharedIsolationEvent(marker))));
    }

    /**
     * Concurrent workflows through one {@code @ApplicationScoped} agent
     * instance each keep their own conversation with the model. Each gets its
     * own turn echoed back and a conversation holding only that turn.
     *
     * <p>Specification section {@code llm-conversational-state}.
     */
    @Test
    public void applicationScopedLlmCallsAreNotCorruptedAcrossConcurrentWorkflows() throws Exception {
        assertConversationsAreIsolated(runConcurrently(marker -> sharedEvents.fire(new SharedIsolationEvent(marker))));
    }

    private Map<String, Observation> runConcurrently(Consumer<String> start) throws Exception {
        coordinator.run(WORKFLOWS, start);
        assertEquals(List.of(), coordinator.failures());
        Map<String, Observation> observed = coordinator.observations(Observation.class);
        assertEquals(WORKFLOWS, observed.size(), "Workflows that recorded an observation " + observed.keySet());
        return observed;
    }

    private static void assertMarkersAreIsolated(Map<String, Observation> observed) {
        observed.forEach(
                (marker, observation) -> assertEquals(marker, observation.marker(), "Marker read back by " + marker));
    }

    private static void assertConversationsAreIsolated(Map<String, Observation> observed) {
        observed.forEach((marker, observation) -> {
            String turn = "turn:" + marker;
            assertEquals(turn, observation.echoed(), "Echoed turn of " + marker);
            assertEquals(turn, observation.history(), "Conversation of " + marker);
        });
    }
}
