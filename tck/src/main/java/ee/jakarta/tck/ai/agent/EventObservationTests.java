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
 * Event observation (specification section <em>Event Observation Rules</em>).
 * An {@code @ApplicationScoped} agent may observe events through a general
 * {@code @Observes} method besides its {@code @Trigger}, and a trigger observes
 * its event whether or not it declares {@code @Observes}, in either scope.
 * {@code EventObservationWorkflowScopedObserverTests} verifies that a
 * {@code @WorkflowScoped} agent may not have a general observer.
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
                        GeneralObserverAgent.class,
                        GeneralObserverTriggerEvent.class,
                        GeneralObservationEvent.class,
                        AppScopedImplicitObservesAgent.class,
                        AppScopedImplicitObservesEvent.class,
                        WorkflowScopedImplicitObservesAgent.class,
                        WorkflowScopedImplicitObservesEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    @Inject
    Event<GeneralObservationEvent> generalObservationEvents;

    public record GeneralObserverTriggerEvent(String payload) {}

    public record GeneralObservationEvent(String payload) {}

    /**
     * Observes events through a general observer method besides its
     * {@code @Trigger}. The trigger is there only because every agent needs
     * one, and its event is never fired.
     */
    @Agent
    @ApplicationScoped
    public static class GeneralObserverAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onTriggerEvent(@Observes GeneralObserverTriggerEvent event) {
            trace.record(Phase.TRIGGER, "onTriggerEvent", event);
        }

        public void onGeneralEvent(@Observes GeneralObservationEvent event) {
            trace.record("onGeneralEvent", event);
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
        generalObservationEvents.fire(new GeneralObservationEvent("test"));

        assertEquals(List.of("onGeneralEvent"), trace.methodNames());
    }

    @Inject
    Event<AppScopedImplicitObservesEvent> appScopedImplicitObservesEvents;

    public record AppScopedImplicitObservesEvent(String payload) {}

    /**
     * Declares its trigger without {@code @Observes}, as most of the
     * specification's examples do.
     */
    @Agent
    @ApplicationScoped
    public static class AppScopedImplicitObservesAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(AppScopedImplicitObservesEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action
        public void act(AppScopedImplicitObservesEvent event) {
            trace.record(Phase.ACTION, "act", event);
        }

        @Outcome
        public void finish(AppScopedImplicitObservesEvent event) {
            trace.record(Phase.OUTCOME, "finish", event);
        }
    }

    /**
     * A {@code @Trigger} of an {@code @ApplicationScoped} agent whose event
     * parameter carries no {@code @Observes} is still invoked by the triggering
     * event and runs the full workflow.
     *
     * <p>Specification section {@code cdi-events}.
     */
    @Test
    public void applicationScopedTriggerWithoutObservesRunsWorkflow() {
        trace.reset();
        appScopedImplicitObservesEvents.fire(new AppScopedImplicitObservesEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.ACTION, Phase.OUTCOME), trace.phases());
        assertEquals(
                "test",
                assertInstanceOf(
                                AppScopedImplicitObservesEvent.class,
                                trace.entry(Phase.TRIGGER).args()[0])
                        .payload());
    }

    @Inject
    Event<WorkflowScopedImplicitObservesEvent> workflowScopedImplicitObservesEvents;

    public record WorkflowScopedImplicitObservesEvent(String payload) {}

    /**
     * Declares no scope, so it is {@code @WorkflowScoped}, and declares its
     * trigger without {@code @Observes}, as most of the specification's
     * examples do.
     */
    @Agent
    public static class WorkflowScopedImplicitObservesAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(WorkflowScopedImplicitObservesEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action
        public void act(WorkflowScopedImplicitObservesEvent event) {
            trace.record(Phase.ACTION, "act", event);
        }

        @Outcome
        public void finish(WorkflowScopedImplicitObservesEvent event) {
            trace.record(Phase.OUTCOME, "finish", event);
        }
    }

    /**
     * A {@code @Trigger} of a {@code @WorkflowScoped} agent whose event
     * parameter carries no {@code @Observes} is still invoked by the triggering
     * event and runs the full workflow.
     *
     * <p>Specification section {@code cdi-events}.
     */
    @Test
    public void workflowScopedTriggerWithoutObservesRunsWorkflow() {
        trace.reset();
        workflowScopedImplicitObservesEvents.fire(new WorkflowScopedImplicitObservesEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.ACTION, Phase.OUTCOME), trace.phases());
        assertEquals(
                "test",
                assertInstanceOf(
                                WorkflowScopedImplicitObservesEvent.class,
                                trace.entry(Phase.TRIGGER).args()[0])
                        .payload());
    }
}
