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

import ee.jakarta.tck.ai.agent.OnExceptionTests.FailingAgent.FailingPhase;
import ee.jakarta.tck.ai.agent.OnExceptionTests.FailingAgent.HandlerResponse;
import ee.jakarta.tck.ai.agent.framework.Causes;
import ee.jakarta.tck.ai.agent.framework.ExecutionTraceRecorder;
import ee.jakarta.tck.ai.agent.framework.ExecutionTraceRecorder.Phase;
import ee.jakarta.tck.ai.agent.framework.ExecutionTraceRecorder.TraceEntry;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.OnException;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Exception handling with {@code @OnException} (specification sections
 * <em>@OnException</em> and <em>Error Handling</em>): which handler runs, what
 * it receives, what happens when it returns normally or rethrows, and what
 * happens when there is none.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.</p>
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class OnExceptionTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "onexception.war")
                .addClasses(
                        AgentDomainException.class,
                        SpecificDomainException.class,
                        FailingAgent.class,
                        FailingAgent.FailingPhase.class,
                        FailingAgent.HandlerResponse.class,
                        FailureEvent.class,
                        HierarchyAgent.class,
                        HierarchyEvent.class,
                        NoHandlerAgent.class,
                        NoHandlerEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    public static class AgentDomainException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public AgentDomainException(String message) {
            super(message);
        }
    }

    @Inject
    Event<FailureEvent> failureEvents;

    @Inject
    FailingAgent failingAgent;

    public record FailureEvent(String payload) {}

    /**
     * Fails in the phase the test selects, and its handler responds as the test
     * selects.
     */
    @Agent
    @ApplicationScoped
    public static class FailingAgent {

        public enum FailingPhase {
            TRIGGER,
            DECISION,
            ACTION,
            OUTCOME
        }

        public enum HandlerResponse {
            /** Returns normally, so the workflow continues. */
            RECOVERS,
            /** Rethrows the exception it received. */
            RETHROWS,
            /** Throws a new exception. */
            THROWS_NEW
        }

        @Inject
        ExecutionTraceRecorder trace;

        private volatile FailingPhase failAt = FailingPhase.ACTION;
        private volatile HandlerResponse response = HandlerResponse.RECOVERS;

        public void configure(FailingPhase failAt, HandlerResponse response) {
            this.failAt = failAt;
            this.response = response;
        }

        @Trigger
        public void onEvent(@Observes FailureEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
            if (failAt == FailingPhase.TRIGGER) throw new AgentDomainException("trigger failure");
        }

        @Decision(order = 1)
        public boolean decide(FailureEvent event) {
            trace.record(Phase.DECISION, "decide", event);
            if (failAt == FailingPhase.DECISION) throw new AgentDomainException("decision failure");
            return true;
        }

        @Action(order = 2)
        public void act(FailureEvent event) {
            trace.record(Phase.ACTION, "act", event);
            if (failAt == FailingPhase.ACTION) throw new AgentDomainException("action failure");
        }

        @Outcome
        public void finish() {
            trace.record(Phase.OUTCOME, "finish");
            if (failAt == FailingPhase.OUTCOME) throw new AgentDomainException("outcome failure");
        }

        @OnException
        public void onError(AgentDomainException ex, FailureEvent event) {
            trace.record(Phase.ON_EXCEPTION, "onError", ex, event);
            switch (response) {
                case RETHROWS -> throw ex;
                case THROWS_NEW -> throw new AgentDomainException("handler failure");
                case RECOVERS -> {}
            }
        }
    }

    /**
     * The handler is invoked when the exception originates in the
     * {@code @Trigger} phase, and because it returns normally the workflow
     * continues with the decision, action and outcome.
     *
     * <p>Specification section {@code error-handling}.
     */
    @Test
    public void triggerFailureInvokesHandler() {
        fire(FailingPhase.TRIGGER, HandlerResponse.RECOVERS);

        assertEquals(
                List.of(Phase.TRIGGER, Phase.ON_EXCEPTION, Phase.DECISION, Phase.ACTION, Phase.OUTCOME),
                trace.phases());
    }

    /**
     * The handler is invoked when the exception originates in the
     * {@code @Decision} phase, and because it returns normally the workflow
     * continues with the action and outcome.
     *
     * <p>Specification section {@code error-handling}.
     */
    @Test
    public void decisionFailureInvokesHandler() {
        fire(FailingPhase.DECISION, HandlerResponse.RECOVERS);

        assertEquals(
                List.of(Phase.TRIGGER, Phase.DECISION, Phase.ON_EXCEPTION, Phase.ACTION, Phase.OUTCOME),
                trace.phases());
    }

    /**
     * The handler is invoked when the exception originates in the
     * {@code @Action} phase, and because it returns normally the workflow
     * continues with the outcome.
     *
     * <p>Specification section {@code error-handling}.
     */
    @Test
    public void actionFailureInvokesHandler() {
        fire(FailingPhase.ACTION, HandlerResponse.RECOVERS);

        assertEquals(
                List.of(Phase.TRIGGER, Phase.DECISION, Phase.ACTION, Phase.ON_EXCEPTION, Phase.OUTCOME),
                trace.phases());
    }

    /**
     * The handler is invoked when the exception originates in the
     * {@code @Outcome} phase, and because it returns normally the workflow
     * completes without propagating the exception.
     *
     * <p>Specification section {@code error-handling}.
     */
    @Test
    public void outcomeFailureInvokesHandler() {
        fire(FailingPhase.OUTCOME, HandlerResponse.RECOVERS);

        assertEquals(
                List.of(Phase.TRIGGER, Phase.DECISION, Phase.ACTION, Phase.OUTCOME, Phase.ON_EXCEPTION),
                trace.phases());
    }

    /**
     * An exception rethrown from a handler ends the workflow before the
     * {@code @Outcome} and propagates to the container.
     *
     * <p>Specification section {@code error-handling}.
     */
    @Test
    public void rethrowFromHandlerTerminatesWorkflow() {
        Throwable thrown = assertThrows(Throwable.class, () -> fire(FailingPhase.ACTION, HandlerResponse.RETHROWS));

        agentExceptionIn(thrown);
        assertFalse(trace.phases().contains(Phase.OUTCOME));
    }

    /**
     * The handler receives the very exception instance that was thrown.
     *
     * <p>Specification section {@code onexception-parameters}.
     */
    @Test
    public void handlerReceivesExactExceptionInstance() {
        Throwable thrown = assertThrows(Throwable.class, () -> fire(FailingPhase.ACTION, HandlerResponse.RETHROWS));

        AgentDomainException cause = agentExceptionIn(thrown);
        assertSame(cause, trace.entry(Phase.ON_EXCEPTION).args()[0]);
    }

    /**
     * An exception thrown inside a handler propagates to the container without
     * re-entering the handler.
     *
     * <p>Specification section {@code error-handling}.
     */
    @Test
    public void handlerExceptionPropagatesWithoutRecursion() {
        Throwable thrown = assertThrows(Throwable.class, () -> fire(FailingPhase.ACTION, HandlerResponse.THROWS_NEW));

        agentExceptionIn(thrown);
        assertEquals(1, trace.entries(Phase.ON_EXCEPTION).size());
    }

    /**
     * After the required exception parameter, a handler receives workflow
     * state. The triggering event is resolved as its second parameter.
     *
     * <p>Specification section {@code onexception-parameters}.
     */
    @Test
    public void handlerReceivesWorkflowStateAfterException() {
        fire(FailingPhase.ACTION, HandlerResponse.RECOVERS);

        TraceEntry handler = trace.entry(Phase.ON_EXCEPTION);
        assertInstanceOf(AgentDomainException.class, handler.args()[0]);
        assertEquals(
                "x", assertInstanceOf(FailureEvent.class, handler.args()[1]).payload());
    }

    @Inject
    Event<HierarchyEvent> hierarchyEvents;

    public static class SpecificDomainException extends AgentDomainException {

        private static final long serialVersionUID = 1L;

        public SpecificDomainException(String message) {
            super(message);
        }
    }

    public record HierarchyEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class HierarchyAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes HierarchyEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action
        public void act(HierarchyEvent event) {
            trace.record(Phase.ACTION, "act", event);
            throw new SpecificDomainException("Specific failure");
        }

        @OnException
        public void onSpecific(SpecificDomainException ex) {
            trace.record(Phase.ON_EXCEPTION, "onSpecific", ex);
        }

        @OnException
        public void onGeneric(AgentDomainException ex) {
            trace.record(Phase.ON_EXCEPTION, "onGeneric", ex);
        }
    }

    /**
     * The most specific handler is selected when several {@code @OnException}
     * methods exist in the same agent.
     *
     * <p>Specification section {@code error-handling}.
     */
    @Test
    public void specificHandlerSelectedOverGeneric() {
        trace.reset();
        hierarchyEvents.fire(new HierarchyEvent("x"));

        assertEquals("onSpecific", trace.entry(Phase.ON_EXCEPTION).methodName());
    }

    @Inject
    Event<NoHandlerEvent> noHandlerEvents;

    public record NoHandlerEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class NoHandlerAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes NoHandlerEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Action
        public void act(NoHandlerEvent event) {
            trace.record(Phase.ACTION, "act", event);
            throw new AgentDomainException("Unhandled failure — no @OnException");
        }

        @Outcome
        public void finish() {
            trace.record(Phase.OUTCOME, "finish");
        }
    }

    /**
     * Without a handler, an exception propagates to the container and the
     * {@code @Outcome} does not run.
     *
     * <p>Specification section {@code error-handling}.
     */
    @Test
    public void uncaughtExceptionPropagatesWithoutHandler() {
        trace.reset();
        Throwable thrown = assertThrows(Throwable.class, () -> noHandlerEvents.fire(new NoHandlerEvent("x")));

        agentExceptionIn(thrown);
        assertFalse(trace.phases().contains(Phase.OUTCOME));
    }

    private void fire(FailingPhase failAt, HandlerResponse response) {
        trace.reset();
        failingAgent.configure(failAt, response);
        failureEvents.fire(new FailureEvent("x"));
    }

    // The container may rethrow the agent's exception as is or wrapped; the
    // spec only says it propagates.
    private static AgentDomainException agentExceptionIn(Throwable thrown) {
        return assertInstanceOf(
                AgentDomainException.class,
                Causes.first(thrown, AgentDomainException.class),
                "No AgentDomainException in the cause chain of " + thrown);
    }
}
