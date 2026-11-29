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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * TCK coverage for scope-dependent event observation. An
 * {@code @ApplicationScoped} agent may observe events through both a
 * {@code @Trigger} method and a general {@code @Observes} observer, whereas a
 * {@code @WorkflowScoped} agent observes only through its {@code @Trigger}
 * method. A trigger observes its event whether or not it declares
 * {@code @Observes}.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class EventObservationTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "eventobservation.war")
                .addClasses(
                        AppScopedObserverAgent.class,
                        EventObservationTriggerEvent.class,
                        GeneralObservationEvent.class,
                        WorkflowScopedObserverAgent.class,
                        WorkflowScopedTriggerEvent.class,
                        ImplicitObservesAgent.class,
                        ImplicitObservesEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    @Inject
    Event<WorkflowScopedTriggerEvent> workflowScopedEvents;

    public record WorkflowScopedTriggerEvent(String payload) {}

    /**
     * Observes events only through its {@code @Trigger}, the one way a
     * workflow-scoped agent may.
     */
    @Agent
    @WorkflowScoped
    public static class WorkflowScopedObserverAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onTriggerEvent(@Observes WorkflowScopedTriggerEvent event) {
            trace.record(Phase.TRIGGER, "onTriggerEvent", event);
        }
    }

    /**
     * A {@code @WorkflowScoped} agent observes an event through its
     * {@code @Trigger} method.
     *
     * <p>Specification section {@code cdi-events}.
     */
    @Test
    public void workflowScopedAgentObservesViaTrigger() {
        trace.reset();
        workflowScopedEvents.fire(new WorkflowScopedTriggerEvent("input"));

        assertEquals(List.of(Phase.TRIGGER), trace.phases());
        assertEquals(List.of("onTriggerEvent"), trace.methodNames());
    }

    @Inject
    Event<GeneralObservationEvent> generalEvents;

    public record EventObservationTriggerEvent(String payload) {}

    public record GeneralObservationEvent(String payload) {}

    /**
     * Observes events through both a {@code @Trigger} and a general observer
     * method.
     */
    @Agent
    @ApplicationScoped
    public static class AppScopedObserverAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onTriggerEvent(@Observes EventObservationTriggerEvent event) {
            trace.record(Phase.TRIGGER, "onTriggerEvent", event);
        }

        // Not a phase, so it is recorded under TRIGGER and told apart by its
        // method name.
        public void onGeneralEvent(@Observes GeneralObservationEvent event) {
            trace.record(Phase.TRIGGER, "onGeneralEvent", event);
        }
    }

    /**
     * An {@code @ApplicationScoped} agent also observes events through a
     * general {@code @Observes} method that is not a {@code @Trigger}.
     *
     * <p>Specification section {@code cdi-events}.
     */
    @Test
    public void applicationScopedAgentObservesViaGeneralObserver() {
        trace.reset();
        generalEvents.fire(new GeneralObservationEvent("input"));

        assertEquals(List.of("onGeneralEvent"), trace.methodNames());
    }

    @Inject
    Event<ImplicitObservesEvent> implicitObservesEvents;

    public record ImplicitObservesEvent(String payload) {}

    /**
     * Declares its trigger without {@code @Observes}, the optional form the
     * specification's own examples use.
     */
    @Agent
    @ApplicationScoped
    public static class ImplicitObservesAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(ImplicitObservesEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action
        public void act(ImplicitObservesEvent event) {
            trace.record(Phase.ACTION, "act", event);
        }

        @Outcome
        public void finish(ImplicitObservesEvent event) {
            trace.record(Phase.OUTCOME, "finish", event);
        }
    }

    /**
     * A {@code @Trigger} whose event parameter carries no {@code @Observes} is
     * still invoked by the triggering event and runs the full workflow.
     *
     * <p>Specification section {@code cdi-events}.
     */
    @Test
    public void triggerWithoutObservesRunsWorkflow() {
        trace.reset();
        implicitObservesEvents.fire(new ImplicitObservesEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.ACTION, Phase.OUTCOME), trace.phases());
        assertEquals(
                "test",
                assertInstanceOf(
                                ImplicitObservesEvent.class,
                                trace.entry(Phase.TRIGGER).args()[0])
                        .payload());
    }
}
