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
import jakarta.annotation.Priority;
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
 * Execution order of the workflow phases (specification section <em>Execution
 * Order</em>). The trigger runs first and the outcome last whatever the source
 * declaration order, and decisions and actions run by {@code @Priority}, then
 * by their {@code order} attribute. Each agent declares its methods in the
 * reverse of their intended execution order, so a trace that follows the sort
 * key proves the rule rather than the declaration order.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class ExecutionOrderTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "executionorder.war")
                .addClasses(
                        OrderAttributeAgent.class,
                        OrderAttributeEvent.class,
                        PriorityAgent.class,
                        PriorityEvent.class,
                        PriorityOverOrderAgent.class,
                        PriorityOverOrderEvent.class,
                        PriorityAndOrderAgent.class,
                        PriorityAndOrderEvent.class,
                        AnchoredAgent.class,
                        AnchoredEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    @Inject
    Event<AnchoredEvent> anchoredEvents;

    public record AnchoredEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class AnchoredAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Outcome
        public void finish() {
            trace.record(Phase.OUTCOME, "finish");
        }

        @Action(order = 1)
        public void act(AnchoredEvent event) {
            trace.record(Phase.ACTION, "act", event);
        }

        @Decision(order = 2)
        public boolean decide(AnchoredEvent event) {
            trace.record(Phase.DECISION, "decide", event);
            return true;
        }

        @Trigger
        public void onEvent(@Observes AnchoredEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }
    }

    /**
     * The trigger runs first and the outcome last regardless of where they are
     * declared, and decisions and actions run in their explicit order.
     * {@link AnchoredAgent} declares its outcome first, its trigger last, and
     * orders its action before its decision.
     *
     * <p>Specification sections {@code workflow-execution} and
     * {@code execution-order}.
     */
    @Test
    public void phasesExecuteInExplicitOrderRegardlessOfDeclaration() {
        trace.reset();
        anchoredEvents.fire(new AnchoredEvent("test"));

        assertEquals(List.of(Phase.TRIGGER, Phase.ACTION, Phase.DECISION, Phase.OUTCOME), trace.phases());
        assertEquals(List.of("onEvent", "act", "decide", "finish"), trace.methodNames());
    }

    @Inject
    Event<OrderAttributeEvent> orderAttributeEvents;

    public record OrderAttributeEvent(String payload) {}

    /**
     * Every action and decision declares {@code order}, as the consistency rule
     * requires.
     */
    @Agent
    @ApplicationScoped
    public static class OrderAttributeAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes OrderAttributeEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action(order = 3)
        public void third() {
            trace.record(Phase.ACTION, "third");
        }

        @Decision(order = 2)
        public boolean second() {
            trace.record(Phase.DECISION, "second");
            return true;
        }

        @Action(order = 1)
        public void first() {
            trace.record(Phase.ACTION, "first");
        }
    }

    /**
     * {@code @Action} and {@code @Decision} methods execute by ascending
     * {@code order} attribute, not source declaration order.
     *
     * <p>Specification sections {@code execution-order} and
     * {@code pattern-intermixed}.
     */
    @Test
    public void orderAttributeIsHonored() {
        trace.reset();
        orderAttributeEvents.fire(new OrderAttributeEvent("x"));

        assertEquals(List.of("onEvent", "first", "second", "third"), trace.methodNames());
    }

    @Inject
    Event<PriorityEvent> priorityEvents;

    public record PriorityEvent(String payload) {}

    /**
     * Every action and decision declares {@code @Priority}, as the consistency
     * rule requires.
     */
    @Agent
    @ApplicationScoped
    public static class PriorityAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes PriorityEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action
        @Priority(3)
        public void third() {
            trace.record(Phase.ACTION, "third");
        }

        @Decision
        @Priority(2)
        public boolean second() {
            trace.record(Phase.DECISION, "second");
            return true;
        }

        @Action
        @Priority(1)
        public void first() {
            trace.record(Phase.ACTION, "first");
        }
    }

    /**
     * {@code @Action} and {@code @Decision} methods execute by ascending
     * {@code @Priority} value, not source declaration order.
     *
     * <p>Specification section {@code execution-order}.
     */
    @Test
    public void priorityIsHonored() {
        trace.reset();
        priorityEvents.fire(new PriorityEvent("x"));

        assertEquals(List.of("onEvent", "first", "second", "third"), trace.methodNames());
    }

    @Inject
    Event<PriorityOverOrderEvent> priorityOverOrderEvents;

    public record PriorityOverOrderEvent(String payload) {}

    /**
     * Each action's {@code order} and {@code @Priority} disagree, so the trace
     * shows which one wins.
     */
    @Agent
    @ApplicationScoped
    public static class PriorityOverOrderAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes PriorityOverOrderEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        // order says this runs first, but @Priority(3) says it runs last.
        @Action(order = 1)
        @Priority(3)
        public void runsThird() {
            trace.record(Phase.ACTION, "runsThird");
        }

        // order says this runs last, but @Priority(1) says it runs first.
        @Action(order = 3)
        @Priority(1)
        public void runsFirst() {
            trace.record(Phase.ACTION, "runsFirst");
        }
    }

    /**
     * When a method declares both, {@code @Priority} takes precedence over the
     * {@code order} attribute.
     *
     * <p>Specification sections {@code execution-order} and
     * {@code pattern-sequential-phases}.
     */
    @Test
    public void priorityTakesPrecedenceOverOrder() {
        trace.reset();
        priorityOverOrderEvents.fire(new PriorityOverOrderEvent("x"));

        assertEquals(List.of("onEvent", "runsFirst", "runsThird"), trace.methodNames());
    }

    @Inject
    Event<PriorityAndOrderEvent> priorityAndOrderEvents;

    public record PriorityAndOrderEvent(String payload) {}

    /**
     * Its actions declare {@code @Priority} and its decision declares only
     * {@code order}, which the consistency rule allows. The decision's
     * {@code order} falls between the two {@code @Priority} values, so the
     * trace shows whether the two kinds of key are compared with each other.
     */
    @Agent
    @ApplicationScoped
    public static class PriorityAndOrderAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes PriorityAndOrderEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action
        @Priority(3)
        public void third() {
            trace.record(Phase.ACTION, "third");
        }

        @Decision(order = 2)
        public boolean second() {
            trace.record(Phase.DECISION, "second");
            return true;
        }

        @Action
        @Priority(1)
        public void first() {
            trace.record(Phase.ACTION, "first");
        }
    }

    /**
     * When some methods declare {@code @Priority} and others only
     * {@code order}, each method's sort key is its {@code @Priority} value or,
     * without one, its {@code order}, and all the keys are compared together.
     *
     * <p>Specification section {@code execution-order}.
     */
    @Test
    public void priorityAndOrderKeysAreComparedTogether() {
        trace.reset();
        priorityAndOrderEvents.fire(new PriorityAndOrderEvent("x"));

        assertEquals(List.of("onEvent", "first", "second", "third"), trace.methodNames());
    }
}
