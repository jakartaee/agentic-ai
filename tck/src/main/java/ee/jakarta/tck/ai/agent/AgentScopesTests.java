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

import ee.jakarta.tck.ai.agent.framework.ExecutionTraceRecorder;
import ee.jakarta.tck.ai.agent.framework.ExecutionTraceRecorder.Phase;
import ee.jakarta.tck.ai.agent.framework.LifecycleRecorder;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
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

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Agent scopes (specification section <em>Agent Scopes</em>).
 * {@code @WorkflowScoped} gives each workflow its own instance, destroyed when
 * the workflow ends however it ends. {@code @ApplicationScoped} shares one
 * instance across workflows and phases.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class AgentScopesTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "agentscopes.war")
                .addClasses(
                        WorkflowScopedAgent.class,
                        WorkflowScopedAgent.Ending.class,
                        WorkflowScopedAgent.RecoverableFailure.class,
                        WorkflowScopedEvent.class,
                        ApplicationScopedAgent.class,
                        ApplicationScopedEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    @Inject
    LifecycleRecorder lifecycle;

    @Inject
    Event<WorkflowScopedEvent> workflowScopedEvents;

    public record WorkflowScopedEvent(String payload) {}

    @Agent
    @WorkflowScoped
    public static class WorkflowScopedAgent {

        /** How the workflow ends. */
        public enum Ending {
            /** Every phase runs. */
            COMPLETES,
            /**
             * The {@code @Decision} returns {@code false}, so the action and
             * outcome never run.
             */
            DECISION_STOPS,
            /** The {@code @Action} throws an exception no handler takes. */
            FAILS,
            /**
             * The {@code @Action} throws, and the {@code @OnException} handler
             * returns normally.
             */
            RECOVERS
        }

        /**
         * Thrown for {@link Ending#RECOVERS}, the one exception type the
         * handler takes.
         */
        public static class RecoverableFailure extends RuntimeException {

            private static final long serialVersionUID = 1L;

            public RecoverableFailure(String message) {
                super(message);
            }
        }

        // Static so the tests can set it without injecting this @WorkflowScoped
        // bean, which has no active context in the test method.
        private static volatile Ending ending = Ending.COMPLETES;

        @Inject
        ExecutionTraceRecorder trace;

        @Inject
        LifecycleRecorder lifecycle;

        private String instanceId;

        public static void setEnding(Ending value) {
            ending = value;
        }

        @PostConstruct
        void init() {
            instanceId = lifecycle.postConstruct(WorkflowScopedAgent.class);
        }

        @Trigger
        public void onEvent(@Observes WorkflowScopedEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event, instanceId);
        }

        @Decision(order = 1)
        public boolean decide(WorkflowScopedEvent event) {
            trace.record(Phase.DECISION, "decide", event, instanceId);
            return ending != Ending.DECISION_STOPS;
        }

        @Action(order = 2)
        public void process(WorkflowScopedEvent event) {
            trace.record(Phase.ACTION, "process", event, instanceId);
            switch (ending) {
                case FAILS -> throw new IllegalStateException("Simulated unhandled @Action failure");
                case RECOVERS -> throw new RecoverableFailure("Simulated recoverable @Action failure");
                default -> {}
            }
        }

        @Outcome
        public void finish(WorkflowScopedEvent event) {
            trace.record(Phase.OUTCOME, "finish", event, instanceId);
        }

        @OnException
        public void handle(RecoverableFailure ex) {
            trace.record(
                    Phase.ON_EXCEPTION,
                    "handle",
                    ex,
                    instanceId,
                    lifecycle.destroyed(WorkflowScopedAgent.class).size());
        }

        @PreDestroy
        void destroy() {
            lifecycle.preDestroy(WorkflowScopedAgent.class, instanceId);
        }
    }

    /**
     * A {@code @WorkflowScoped} agent gets a distinct instance per workflow,
     * and that one instance serves every phase of its workflow. Two sequential
     * workflows each construct one instance, and every phase records the id of
     * its own workflow's instance.
     *
     * <p>Specification section {@code workflowscoped}.
     */
    @Test
    public void workflowScopedAgentHasOneInstancePerWorkflow() {
        lifecycle.reset(WorkflowScopedAgent.class);
        trace.reset();
        workflowScopedEvents.fire(new WorkflowScopedEvent("workflow-1"));
        workflowScopedEvents.fire(new WorkflowScopedEvent("workflow-2"));

        assertEquals(
                List.of(
                        Phase.TRIGGER,
                        Phase.DECISION,
                        Phase.ACTION,
                        Phase.OUTCOME,
                        Phase.TRIGGER,
                        Phase.DECISION,
                        Phase.ACTION,
                        Phase.OUTCOME),
                trace.phases());
        List<String> ids = lifecycle.constructed(WorkflowScopedAgent.class);
        assertEquals(2, ids.size());
        assertNotEquals(ids.get(1), ids.get(0));
        List<String> expected =
                List.of(ids.get(0), ids.get(0), ids.get(0), ids.get(0), ids.get(1), ids.get(1), ids.get(1), ids.get(1));
        assertEquals(expected, trace.argsAt(1));
    }

    /**
     * A {@code @WorkflowScoped} agent's instance is destroyed, exactly once,
     * after its workflow completes through the {@code @Outcome}. The test
     * observes the destruction through {@code @PreDestroy}.
     *
     * <p>Specification section {@code workflowscoped}.
     */
    @Test
    public void workflowScopedAgentIsDestroyedWhenWorkflowCompletes() {
        lifecycle.reset(WorkflowScopedAgent.class);
        trace.reset();
        workflowScopedEvents.fire(new WorkflowScopedEvent("workflow-1"));

        assertEquals(List.of(Phase.TRIGGER, Phase.DECISION, Phase.ACTION, Phase.OUTCOME), trace.phases());
        assertEquals(1, lifecycle.destroyed(WorkflowScopedAgent.class).size());
        assertEquals(lifecycle.constructed(WorkflowScopedAgent.class), lifecycle.destroyed(WorkflowScopedAgent.class));
    }

    /**
     * A {@code @WorkflowScoped} agent's instance is destroyed, exactly once,
     * after a {@code @Decision} ends its workflow early, although the
     * {@code @Action} and {@code @Outcome} never run.
     *
     * <p>Specification section {@code workflowscoped}.
     */
    @Test
    public void workflowScopedAgentIsDestroyedWhenDecisionStopsWorkflow() {
        lifecycle.reset(WorkflowScopedAgent.class);
        trace.reset();
        WorkflowScopedAgent.setEnding(WorkflowScopedAgent.Ending.DECISION_STOPS);
        try {
            workflowScopedEvents.fire(new WorkflowScopedEvent("workflow-1"));
        } finally {
            WorkflowScopedAgent.setEnding(WorkflowScopedAgent.Ending.COMPLETES);
        }

        assertEquals(List.of(Phase.TRIGGER, Phase.DECISION), trace.phases());
        assertEquals(1, lifecycle.destroyed(WorkflowScopedAgent.class).size());
        assertEquals(lifecycle.constructed(WorkflowScopedAgent.class), lifecycle.destroyed(WorkflowScopedAgent.class));
    }

    /**
     * A {@code @WorkflowScoped} agent's instance is destroyed, exactly once,
     * after its workflow fails. The {@code @Action} throws and the workflow
     * never reaches its {@code @Outcome}, but the instance is still destroyed.
     *
     * <p>Specification section {@code workflowscoped}.
     */
    @Test
    public void workflowScopedAgentIsDestroyedWhenWorkflowFails() {
        lifecycle.reset(WorkflowScopedAgent.class);
        trace.reset();
        WorkflowScopedAgent.setEnding(WorkflowScopedAgent.Ending.FAILS);
        try {
            workflowScopedEvents.fire(new WorkflowScopedEvent("workflow-1"));
        } catch (Exception expected) {
            // The failure propagates to the container.
        } finally {
            WorkflowScopedAgent.setEnding(WorkflowScopedAgent.Ending.COMPLETES);
        }

        assertEquals(List.of(Phase.TRIGGER, Phase.DECISION, Phase.ACTION), trace.phases());
        assertEquals(1, lifecycle.destroyed(WorkflowScopedAgent.class).size());
        assertEquals(lifecycle.constructed(WorkflowScopedAgent.class), lifecycle.destroyed(WorkflowScopedAgent.class));
    }

    /**
     * A {@code @WorkflowScoped} agent's instance stays active when a phase
     * throws. The one instance, not yet destroyed, serves the
     * {@code @OnException} handler and, once the handler recovers, the
     * {@code @Outcome}, and it is destroyed exactly once when the workflow
     * completes.
     *
     * <p>Specification section {@code workflowscoped}.
     */
    @Test
    public void workflowScopedAgentServesHandlerAndOutcomeAfterException() {
        lifecycle.reset(WorkflowScopedAgent.class);
        trace.reset();
        WorkflowScopedAgent.setEnding(WorkflowScopedAgent.Ending.RECOVERS);
        try {
            workflowScopedEvents.fire(new WorkflowScopedEvent("workflow-1"));
        } finally {
            WorkflowScopedAgent.setEnding(WorkflowScopedAgent.Ending.COMPLETES);
        }

        assertEquals(
                List.of(Phase.TRIGGER, Phase.DECISION, Phase.ACTION, Phase.ON_EXCEPTION, Phase.OUTCOME),
                trace.phases());
        List<String> ids = lifecycle.constructed(WorkflowScopedAgent.class);
        assertEquals(1, ids.size());
        assertEquals(Collections.nCopies(5, ids.get(0)), trace.argsAt(1));
        assertEquals(0, trace.entry(Phase.ON_EXCEPTION).args()[2], "Instances destroyed before the handler ran");
        assertEquals(ids, lifecycle.destroyed(WorkflowScopedAgent.class));
    }

    @Inject
    Event<ApplicationScopedEvent> applicationScopedEvents;

    public record ApplicationScopedEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class ApplicationScopedAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Inject
        LifecycleRecorder lifecycle;

        private String instanceId;

        @PostConstruct
        void init() {
            instanceId = lifecycle.postConstruct(ApplicationScopedAgent.class);
        }

        @Trigger
        public void onEvent(@Observes ApplicationScopedEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event, instanceId);
        }

        @Action
        public void process(ApplicationScopedEvent event) {
            trace.record(Phase.ACTION, "process", event, instanceId);
        }

        @Outcome
        public void finish(ApplicationScopedEvent event) {
            trace.record(Phase.OUTCOME, "finish", event, instanceId);
        }
    }

    /**
     * An {@code @ApplicationScoped} agent has one instance, shared by every
     * workflow and every phase. Its {@code @PostConstruct} runs exactly once
     * however many workflows are fired, and every phase of two sequential
     * workflows records that instance's id.
     *
     * <p>Specification section {@code applicationscoped}.
     */
    @Test
    public void applicationScopedAgentHasOneInstanceForAllWorkflows() {
        trace.reset();
        applicationScopedEvents.fire(new ApplicationScopedEvent("first"));
        applicationScopedEvents.fire(new ApplicationScopedEvent("second"));

        assertEquals(
                List.of(Phase.TRIGGER, Phase.ACTION, Phase.OUTCOME, Phase.TRIGGER, Phase.ACTION, Phase.OUTCOME),
                trace.phases());
        List<String> ids = lifecycle.constructed(ApplicationScopedAgent.class);
        assertEquals(1, ids.size());
        assertEquals(Collections.nCopies(6, ids.get(0)), trace.argsAt(1));
    }
}
