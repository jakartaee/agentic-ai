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
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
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

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The workflow shapes the specification allows (section <em>Workflow
 * Patterns</em>, and the cardinalities under <em>Workflow Phases and
 * Annotations</em>): every phase but the trigger is optional, actions may be
 * sequential, and decisions and actions may be intermixed.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.</p>
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class WorkflowPatternsTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "workflowpatterns.war")
                .addClasses(
                        MinimalistAgent.class,
                        MinimalistEvent.class,
                        TriggerActionAgent.class,
                        TriggerActionEvent.class,
                        NoOutcomeAgent.class,
                        NoOutcomeEvent.class,
                        LinearAgent.class,
                        LinearEvent.class,
                        OutcomeOnlyAgent.class,
                        OutcomeOnlyEvent.class,
                        IntermixedAgent.class,
                        IntermixedEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    @Inject
    Event<MinimalistEvent> minimalistEvents;

    public record MinimalistEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class MinimalistAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes MinimalistEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }
    }

    /**
     * An agent with only a {@code @Trigger} is a complete workflow. Firing the
     * event runs the trigger and the workflow completes.
     *
     * <p>Specification section {@code workflow-patterns}.
     */
    @Test
    public void triggerOnlyWorkflowCompletes() {
        trace.reset();
        minimalistEvents.fire(new MinimalistEvent("test"));

        assertEquals(List.of(Phase.TRIGGER), trace.phases());
    }

    @Inject
    Event<TriggerActionEvent> triggerActionEvents;

    public record TriggerActionEvent(String payload) {}

    /** The Trigger + Action pattern, with no decision and no outcome. */
    @Agent
    @ApplicationScoped
    public static class TriggerActionAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes TriggerActionEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action
        public void act(TriggerActionEvent event) {
            trace.record(Phase.ACTION, "act", event);
        }
    }

    /**
     * An agent with only a {@code @Trigger} and an {@code @Action} is a
     * complete workflow. The action runs after the trigger, and the workflow
     * completes without an outcome.
     *
     * <p>Specification section {@code pattern-trigger-action}.
     */
    @Test
    public void triggerAndActionWorkflowCompletes() {
        trace.reset();
        triggerActionEvents.fire(new TriggerActionEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.ACTION), trace.phases());
    }

    @Inject
    Event<NoOutcomeEvent> noOutcomeEvents;

    public record NoOutcomeEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class NoOutcomeAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes NoOutcomeEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Decision(order = 1)
        public boolean decide(NoOutcomeEvent event) {
            trace.record(Phase.DECISION, "decide", event);
            return true;
        }

        @Action(order = 2)
        public void act(NoOutcomeEvent event) {
            trace.record(Phase.ACTION, "act", event);
        }
    }

    /**
     * A workflow without an {@code @Outcome} completes after its last action.
     *
     * <p>Specification section {@code workflow-patterns}.
     */
    @Test
    public void workflowWithoutOutcomeCompletes() {
        trace.reset();
        noOutcomeEvents.fire(new NoOutcomeEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.DECISION, Phase.ACTION), trace.phases());
    }

    @Inject
    Event<LinearEvent> linearEvents;

    public record LinearEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class LinearAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes LinearEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action(order = 1)
        public void firstAction(LinearEvent event) {
            trace.record(Phase.ACTION, "firstAction", event);
        }

        @Action(order = 2)
        public void secondAction(LinearEvent event) {
            trace.record(Phase.ACTION, "secondAction", event);
        }

        @Action(order = 3)
        public void thirdAction(LinearEvent event) {
            trace.record(Phase.ACTION, "thirdAction", event);
        }

        @Outcome
        public void finish() {
            trace.record(Phase.OUTCOME, "finish");
        }
    }

    /**
     * Several explicitly ordered {@code @Action} phases execute sequentially
     * without any {@code @Decision}.
     *
     * <p>Specification section {@code pattern-sequential-phases}.
     */
    @Test
    public void sequentialActionsExecuteInOrder() {
        trace.reset();
        linearEvents.fire(new LinearEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.ACTION, Phase.ACTION, Phase.ACTION, Phase.OUTCOME), trace.phases());
        assertEquals(List.of("onEvent", "firstAction", "secondAction", "thirdAction", "finish"), trace.methodNames());
    }

    @Inject
    Event<OutcomeOnlyEvent> outcomeOnlyEvents;

    public record OutcomeOnlyEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class OutcomeOnlyAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes OutcomeOnlyEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Decision
        public boolean decide(OutcomeOnlyEvent event) {
            trace.record(Phase.DECISION, "decide", event);
            return true;
        }

        @Outcome
        public void finish() {
            trace.record(Phase.OUTCOME, "finish");
        }
    }

    /**
     * A {@code @Decision} proceeds directly to the {@code @Outcome} when no
     * {@code @Action} is declared.
     *
     * <p>Specification section {@code workflow-patterns}.
     */
    @Test
    public void decisionProceedsDirectlyToOutcome() {
        trace.reset();
        outcomeOnlyEvents.fire(new OutcomeOnlyEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.DECISION, Phase.OUTCOME), trace.phases());
    }

    @Inject
    Event<IntermixedEvent> intermixedEvents;

    public record IntermixedEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class IntermixedAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes IntermixedEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Decision(order = 1)
        public boolean firstDecide(IntermixedEvent event) {
            trace.record(Phase.DECISION, "firstDecide", event);
            return true;
        }

        @Action(order = 2)
        public void firstAction(IntermixedEvent event) {
            trace.record(Phase.ACTION, "firstAction", event);
        }

        @Decision(order = 3)
        public boolean secondDecide(IntermixedEvent event) {
            trace.record(Phase.DECISION, "secondDecide", event);
            return true;
        }

        @Action(order = 4)
        public void secondAction(IntermixedEvent event) {
            trace.record(Phase.ACTION, "secondAction", event);
        }

        @Outcome
        public void finish() {
            trace.record(Phase.OUTCOME, "finish");
        }
    }

    /**
     * Alternating {@code @Decision} and {@code @Action} phases all execute, in
     * their explicit order, through to the {@code @Outcome}.
     *
     * <p>Specification section {@code pattern-intermixed}.
     */
    @Test
    public void intermixedDecisionsAndActionsExecuteInOrder() {
        trace.reset();
        intermixedEvents.fire(new IntermixedEvent("test"));

        assertEquals(
                List.of(Phase.TRIGGER, Phase.DECISION, Phase.ACTION, Phase.DECISION, Phase.ACTION, Phase.OUTCOME),
                trace.phases());
        assertEquals(
                List.of("onEvent", "firstDecide", "firstAction", "secondDecide", "secondAction", "finish"),
                trace.methodNames());
    }
}
