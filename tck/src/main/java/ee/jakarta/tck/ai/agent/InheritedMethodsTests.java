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

/**
 * Inherited phase methods (specification section <em>Inherited Methods</em>).
 * A phase method declared on a superclass is inherited and participates in the
 * workflow, an unannotated override does not participate, and an annotated
 * override replaces the inherited phase rather than adding a second one.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class InheritedMethodsTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "inheritedmethods.war")
                .addClasses(
                        BaseActionAgent.class,
                        InheritingAgent.class,
                        InheritEvent.class,
                        OverridingAgent.class,
                        OverrideEvent.class,
                        BaseTriggerOutcomeAgent.class,
                        ReannotatingAgent.class,
                        ReannotateEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    /**
     * Superclass, not itself an {@code @Agent}, that declares an
     * {@code @Action}. {@code InheritingAgent} inherits it and
     * {@code OverridingAgent} overrides it without the annotation.
     */
    public static class BaseActionAgent {

        @Inject
        protected ExecutionTraceRecorder trace;

        @Action
        public void act() {
            trace.record(Phase.ACTION, "act");
        }
    }

    @Inject
    Event<InheritEvent> inheritEvents;

    public record InheritEvent(String payload) {}

    /** Inherits {@link BaseActionAgent#act()} without overriding it. */
    @Agent
    @ApplicationScoped
    public static class InheritingAgent extends BaseActionAgent {

        @Trigger
        public void onEvent(@Observes InheritEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }
    }

    /**
     * A phase method declared on a superclass is inherited and participates in
     * the workflow.
     *
     * <p>Specification section {@code inherited-methods}.
     */
    @Test
    public void inheritedActionParticipates() {
        trace.reset();
        inheritEvents.fire(new InheritEvent("input"));

        assertEquals(List.of(Phase.TRIGGER, Phase.ACTION), trace.phases());
    }

    @Inject
    Event<OverrideEvent> overrideEvents;

    public record OverrideEvent(String payload) {}

    /**
     * Overrides {@link BaseActionAgent#act()} without re-applying
     * {@code @Action}. Annotations are not carried onto an override, so the
     * method is not a phase.
     */
    @Agent
    @ApplicationScoped
    public static class OverridingAgent extends BaseActionAgent {

        @Trigger
        public void onEvent(@Observes OverrideEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        // Intentionally unannotated, so it must not run as an @Action phase. It
        // records, so the trace shows it if it does.
        @Override
        public void act() {
            trace.record(Phase.ACTION, "overridingAct");
        }
    }

    /**
     * An override that drops the phase annotation does not participate in the
     * workflow.
     *
     * <p>Specification section {@code inherited-methods}.
     */
    @Test
    public void unannotatedOverrideDoesNotParticipate() {
        trace.reset();
        overrideEvents.fire(new OverrideEvent("input"));

        assertEquals(List.of(Phase.TRIGGER), trace.phases());
    }

    @Inject
    Event<ReannotateEvent> reannotateEvents;

    public record ReannotateEvent(String payload) {}

    /**
     * Superclass, not itself an {@code @Agent}, that declares a
     * {@code @Trigger} and an {@code @Outcome}.
     */
    public static class BaseTriggerOutcomeAgent {

        @Inject
        protected ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes ReannotateEvent event) {
            trace.record(Phase.TRIGGER, "baseOnEvent", event);
        }

        @Outcome
        public void finish() {
            trace.record(Phase.OUTCOME, "baseFinish");
        }
    }

    /**
     * Overrides the inherited trigger and outcome and re-applies their
     * annotations, so it still has one of each.
     */
    @Agent
    @ApplicationScoped
    public static class ReannotatingAgent extends BaseTriggerOutcomeAgent {

        @Override
        @Trigger
        public void onEvent(@Observes ReannotateEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Override
        @Outcome
        public void finish() {
            trace.record(Phase.OUTCOME, "finish");
        }
    }

    /**
     * An annotated override of an inherited {@code @Trigger} or
     * {@code @Outcome} replaces it rather than adding a second one, so the
     * agent deploys and each override runs once.
     *
     * <p>Specification sections {@code inherited-methods},
     * {@code trigger-cardinality} and {@code outcome-cardinality}.
     */
    @Test
    public void reannotatedOverridesReplaceInheritedPhases() {
        trace.reset();
        reannotateEvents.fire(new ReannotateEvent("input"));

        assertEquals(List.of("onEvent", "finish"), trace.methodNames());
    }
}
