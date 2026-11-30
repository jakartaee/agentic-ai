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
import ee.jakarta.tck.ai.agent.framework.ExecutionTraceRecorder.TraceEntry;
import ee.jakarta.tck.ai.agent.framework.LifecycleRecorder;
import ee.jakarta.tck.ai.agent.framework.TckPrompts;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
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
 * Workflow context (specification section <em>Workflow Context</em>). Every
 * workflow invocation gets a fresh workflow context, including one started by
 * an event that a phase of another workflow fires. The tests run such a nested
 * workflow and check that it and the enclosing workflow keep their own phase
 * outputs, conversations and {@code @WorkflowScoped} instances.
 *
 * <p>Uses {@code @TestInstance(PER_CLASS)} with inline {@code trace.reset()}
 * because {@code @BeforeEach} does not run reliably between methods of an
 * Arquillian test class inside the container.
 */
@ExtendWith(ArquillianExtension.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class WorkflowContextTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "workflowcontext.war")
                .addClasses(OuterEvent.class, InnerEvent.class, Note.class, OuterAgent.class, InnerAgent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    @Inject
    LifecycleRecorder lifecycle;

    @Inject
    Event<OuterEvent> outerEvents;

    public record OuterEvent(String payload) {}

    public record InnerEvent(String payload) {}

    /**
     * Returned by both triggers. Because both workflows produce the same type,
     * a shared context would hand the enclosing workflow's outcome the nested
     * workflow's more recent note.
     */
    public record Note(String value) {}

    /**
     * Its {@code @Action} talks to the model and then fires the event that
     * starts the nested workflow. Its {@code @Outcome} records what it sees
     * once that workflow has ended.
     */
    @Agent
    @WorkflowScoped
    public static class OuterAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Inject
        LifecycleRecorder lifecycle;

        @Inject
        LargeLanguageModel llm;

        @Inject
        Event<InnerEvent> innerEvents;

        private String instanceId;

        @PostConstruct
        void init() {
            instanceId = lifecycle.postConstruct(OuterAgent.class);
        }

        @Trigger
        public Note onEvent(@Observes OuterEvent event) {
            trace.record(Phase.TRIGGER, "outerTrigger", event);
            return new Note("outer");
        }

        @Action
        public void act(OuterEvent event) {
            trace.record(Phase.ACTION, "outerAction", llm.query("turn:{}", "outer"));
            innerEvents.fire(new InnerEvent("inner"));
        }

        @Outcome
        public void finish(Note note) {
            trace.record(
                    Phase.OUTCOME,
                    "outerOutcome",
                    note.value(),
                    llm.query(TckPrompts.HISTORY),
                    lifecycle.destroyed(InnerAgent.class).size(),
                    lifecycle.destroyed(OuterAgent.class).size());
        }

        @PreDestroy
        void destroy() {
            lifecycle.preDestroy(OuterAgent.class, instanceId);
        }
    }

    @Agent
    @WorkflowScoped
    public static class InnerAgent {

        @Inject
        ExecutionTraceRecorder trace;

        @Inject
        LifecycleRecorder lifecycle;

        @Inject
        LargeLanguageModel llm;

        private String instanceId;

        @PostConstruct
        void init() {
            instanceId = lifecycle.postConstruct(InnerAgent.class);
        }

        @Trigger
        public Note onEvent(@Observes InnerEvent event) {
            trace.record(Phase.TRIGGER, "innerTrigger", event);
            return new Note("inner");
        }

        @Action
        public void act(InnerEvent event) {
            trace.record(Phase.ACTION, "innerAction", llm.query("turn:{}", "inner"));
        }

        @Outcome
        public void finish(Note note) {
            trace.record(Phase.OUTCOME, "innerOutcome", note.value(), llm.query(TckPrompts.HISTORY));
        }

        @PreDestroy
        void destroy() {
            lifecycle.preDestroy(InnerAgent.class, instanceId);
        }
    }

    /**
     * An event fired from a phase that reaches another agent's {@code @Trigger}
     * starts a separate workflow, which runs to completion before the firing
     * phase continues. Its {@code @WorkflowScoped} instance is its own and is
     * destroyed when it ends, before the enclosing workflow's {@code @Outcome}
     * runs.
     *
     * <p>Specification section {@code workflow-context}.
     */
    @Test
    public void nestedTriggerStartsItsOwnWorkflow() {
        runNestedWorkflows();

        assertEquals(
                List.of("outerTrigger", "outerAction", "innerTrigger", "innerAction", "innerOutcome", "outerOutcome"),
                trace.methodNames());
        assertEquals(1, lifecycle.constructed(InnerAgent.class).size());
        assertEquals(lifecycle.constructed(InnerAgent.class), lifecycle.destroyed(InnerAgent.class));
        assertEquals(1, trace.entry("outerOutcome").args()[2], "Inner instances destroyed before the outer outcome");
    }

    /**
     * A nested workflow leaves the enclosing workflow's context intact. The
     * enclosing {@code @WorkflowScoped} instance survives the nested workflow,
     * serves the {@code @Outcome} and is destroyed only when its own workflow
     * ends, and its {@code @Outcome} receives the enclosing trigger's output
     * rather than the nested trigger's output of the same type.
     *
     * <p>Specification section {@code workflow-context}.
     */
    @Test
    public void nestedWorkflowLeavesEnclosingWorkflowIntact() {
        runNestedWorkflows();

        TraceEntry outcome = trace.entry("outerOutcome");
        assertEquals("outer", outcome.args()[0], "Note received by the outer outcome");
        assertEquals(0, outcome.args()[3], "Outer instances destroyed before the outer outcome");
        assertEquals(1, lifecycle.constructed(OuterAgent.class).size());
        assertEquals(lifecycle.constructed(OuterAgent.class), lifecycle.destroyed(OuterAgent.class));
    }

    /**
     * A nested workflow has its own conversation with the model. Each
     * workflow's conversation holds only its own turn.
     *
     * <p>Specification section {@code workflow-context}.
     */
    @Test
    public void nestedWorkflowHasItsOwnConversation() {
        runNestedWorkflows();

        assertEquals("turn:outer", trace.entry("outerOutcome").args()[1], "Conversation of the outer workflow");
        assertEquals("turn:inner", trace.entry("innerOutcome").args()[1], "Conversation of the inner workflow");
    }

    private void runNestedWorkflows() {
        lifecycle.reset(OuterAgent.class);
        lifecycle.reset(InnerAgent.class);
        trace.reset();
        outerEvents.fire(new OuterEvent("outer"));
    }
}
