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
 * Workflow patterns (specification section <em>Workflow Patterns</em>). Only the
 * {@code @Trigger} is required, so a trigger alone is a complete workflow and
 * any other phase may be left out. The patterns the section illustrates run in
 * other classes, trigger and action in {@link EventObservationTests} and
 * sequential and intermixed phases in {@link ExecutionOrderTests}.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class WorkflowPatternsTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "workflowpatterns.war")
                .addClasses(
                        MinimalistAgent.class, MinimalistEvent.class, OutcomeOnlyAgent.class, OutcomeOnlyEvent.class)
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
     * <p>Specification sections {@code workflow-patterns} and
     * {@code action-cardinality}.
     */
    @Test
    public void decisionProceedsDirectlyToOutcome() {
        trace.reset();
        outcomeOnlyEvents.fire(new OutcomeOnlyEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.DECISION, Phase.OUTCOME), trace.phases());
    }
}
