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
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InterceptorBinding;
import jakarta.interceptor.InvocationContext;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Interceptors (specification section <em>Interceptors</em>). CDI interceptors
 * apply to an agent's phases, which holds only if the implementation invokes
 * them through the bean rather than on the raw instance. What CDI guarantees
 * for any managed bean, such as injection and discovery, is left to the CDI
 * TCK.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class InterceptorsTests {

    // AgentInterceptorImpl carries no @Priority. Enabling it both ways would
    // enable it twice.
    private static final String BEANS_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <beans xmlns="https://jakarta.ee/xml/ns/jakartaee"
                   xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                   xsi:schemaLocation="https://jakarta.ee/xml/ns/jakartaee
                       https://jakarta.ee/xml/ns/jakartaee/beans_4_0.xsd"
                   version="4.0">
                <interceptors>
                    <class>%s</class>
                </interceptors>
            </beans>
            """.formatted(AgentInterceptorImpl.class.getName());

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "interceptors.war")
                .addClasses(
                        InterceptedAgent.class,
                        InterceptedEvent.class,
                        AgentInterceptorBinding.class,
                        AgentInterceptorImpl.class)
                .addAsWebInfResource(new StringAsset(BEANS_XML), "beans.xml");
    }

    @Inject
    Event<InterceptedEvent> interceptedEvents;

    @Inject
    ExecutionTraceRecorder trace;

    @InterceptorBinding
    @Target({ElementType.TYPE, ElementType.METHOD})
    @Retention(RetentionPolicy.RUNTIME)
    @Inherited
    public @interface AgentInterceptorBinding {}

    // No @Priority. The interceptor is enabled through the <interceptors>
    // element of BEANS_XML.
    @AgentInterceptorBinding
    @Interceptor
    public static class AgentInterceptorImpl {

        @Inject
        ExecutionTraceRecorder trace;

        @AroundInvoke
        public Object intercept(InvocationContext ctx) throws Exception {
            trace.record(Phase.ACTION, "interceptorBefore", ctx.getMethod().getName());
            try {
                return ctx.proceed();
            } finally {
                trace.record(Phase.ACTION, "interceptorAfter", ctx.getMethod().getName());
            }
        }
    }

    public record InterceptedEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class InterceptedAgent {

        @Inject
        ExecutionTraceRecorder trace;

        // No @Observes, so the implementation rather than CDI event delivery
        // invokes the trigger.
        @Trigger
        @AgentInterceptorBinding
        public void onEvent(InterceptedEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
        }

        @Decision(order = 1)
        @AgentInterceptorBinding
        public boolean decide(InterceptedEvent event) {
            trace.record(Phase.DECISION, "decide", event);
            return true;
        }

        @Action(order = 2)
        @AgentInterceptorBinding
        public void process(InterceptedEvent event) {
            trace.record(Phase.ACTION, "process", event);
            throw new IllegalStateException("Simulated action failure");
        }

        @Outcome
        @AgentInterceptorBinding
        public void finish(InterceptedEvent event) {
            trace.record(Phase.OUTCOME, "finish", event);
        }

        @OnException
        @AgentInterceptorBinding
        public void handle(IllegalStateException ex) {
            trace.record(Phase.ON_EXCEPTION, "handle", ex);
        }
    }

    /**
     * A CDI interceptor bound through a custom {@code @InterceptorBinding} runs
     * around every phase: the {@code @Trigger}, the {@code @Decision}, the
     * {@code @Action}, the {@code @OnException} handler for the action's
     * exception, and the {@code @Outcome}.
     *
     * <p>Specification section {@code interceptors}.
     */
    @Test
    public void cdiInterceptorExecutesAroundEveryPhase() {
        trace.reset();
        interceptedEvents.fire(new InterceptedEvent("test"));

        List<String> names = trace.methodNames();
        assertEquals(
                List.of(
                        "interceptorBefore",
                        "onEvent",
                        "interceptorAfter",
                        "interceptorBefore",
                        "decide",
                        "interceptorAfter",
                        "interceptorBefore",
                        "process",
                        "interceptorAfter",
                        "interceptorBefore",
                        "handle",
                        "interceptorAfter",
                        "interceptorBefore",
                        "finish",
                        "interceptorAfter"),
                names);
    }
}
