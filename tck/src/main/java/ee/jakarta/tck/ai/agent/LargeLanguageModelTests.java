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
import ee.jakarta.tck.ai.agent.framework.TckPrompts;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LLMException;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Trigger;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.json.bind.JsonbBuilder;
import jakarta.json.bind.JsonbException;
import jakarta.json.bind.annotation.JsonbTypeSerializer;
import jakarta.json.bind.serializer.JsonbSerializer;
import jakarta.json.bind.serializer.SerializationContext;
import jakarta.json.stream.JsonGenerator;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.EmptyAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The {@link LargeLanguageModel} facade contract, verified against the
 * implementation's facade, whose model echoes prompts and answers the
 * {@link TckPrompts} as the TCK Reference Guide requires.
 *
 * <p>The facade is used from inside an agent, as applications use it. A test
 * writes the call it wants made, such as {@code llm -> llm.query(null)}, and
 * passes it to {@code callInsideWorkflow}, which fires an {@link LlmCallEvent}
 * carrying it. {@link LlmCallAgent} makes the call in its trigger and records
 * what it returned or threw, which {@code callInsideWorkflow} returns to the
 * test. Writing the call out names the exact overload and arguments, including
 * a deliberately null one. Only {@code facadeIsUsableOutsideWorkflowContext}
 * calls the facade directly.
 *
 * <p>The tests verify that the implementation converts with Jakarta JSON
 * Binding, choosing values whose JSON Binding text differs from their
 * {@code toString()}, and compare JSON by parsing it back rather than by its
 * text, whose property order and formatting are JSON Binding's concern.
 */
@ExtendWith(ArquillianExtension.class)
public class LargeLanguageModelTests {

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "largelanguagemodel.war")
                .addClasses(
                        LlmCallAgent.class,
                        LlmCallEvent.class,
                        ConversationAgent.class,
                        ConversationEvent.class,
                        PersonFixture.class,
                        PriorityFixture.class,
                        NonSerializableParam.class,
                        NonSerializableParam.Serializer.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    @Inject
    Event<LlmCallEvent> calls;

    /** A structured value that round-trips through Jakarta JSON Binding. */
    public record PersonFixture(String name, int age) {}

    /**
     * An enum whose {@code toString()} differs from its name, which JSON
     * Binding uses.
     */
    public enum PriorityFixture {
        HIGH;

        @Override
        public String toString() {
            return "High priority";
        }
    }

    /**
     * Carries one call to make on the facade from inside a workflow.
     *
     * @param call the call, given the agent's facade
     */
    public record LlmCallEvent(Function<LargeLanguageModel, Object> call) {}

    /**
     * Makes the call an {@link LlmCallEvent} carries on its facade, inside the
     * workflow the event starts, and records what the call returned or threw.
     */
    @Agent
    @ApplicationScoped
    public static class LlmCallAgent {

        @Inject
        LargeLanguageModel llm;

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onCall(@Observes LlmCallEvent event) {
            Object result;
            try {
                result = event.call().apply(llm);
            } catch (RuntimeException e) {
                result = e;
            }
            trace.record(Phase.TRIGGER, "onCall", result);
        }
    }

    /**
     * A null prompt on {@code query(String)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullPromptThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query(null)));
    }

    /**
     * A null prompt on {@code query(String, Object...)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullPromptWithParamsThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query(null, "x")));
    }

    /**
     * A null prompt on {@code query(String, Class)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullPromptOnTypedOverloadThrowsIllegalArgumentException() {
        assertInstanceOf(
                IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query(null, PersonFixture.class)));
    }

    /**
     * A null result type on {@code query(String, Class)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullResultTypeThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query("p", (Class<?>) null)));
    }

    /**
     * A null prompt on {@code query(String, Class, Object...)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullPromptOnTypedVarargsOverloadThrowsIllegalArgumentException() {
        assertInstanceOf(
                IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query(null, PersonFixture.class, "x")));
    }

    /**
     * A null result type on {@code query(String, Class, Object...)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullResultTypeOnTypedVarargsOverloadThrowsIllegalArgumentException() {
        assertInstanceOf(
                IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query("p", (Class<?>) null, "x")));
    }

    /**
     * More parameters than {@code {}} placeholders throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void arityMoreParamsThanPlaceholdersThrows() {
        assertInstanceOf(IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query("one {} here", "a", "b")));
    }

    /**
     * Fewer parameters than {@code {}} placeholders throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void arityFewerParamsThanPlaceholdersThrows() {
        assertInstanceOf(IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query("two {} and {}", "only")));
    }

    /**
     * More parameters than {@code {}} placeholders on the typed varargs
     * overload throws {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void arityMismatchOnTypedVarargsOverloadThrows() {
        assertInstanceOf(
                IllegalArgumentException.class,
                callInsideWorkflow(llm -> llm.query("one {} here", PersonFixture.class, "a", "b")));
    }

    /**
     * A prompt with no placeholder given more than one parameter throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void noPlaceholderRejectsMultipleParams() {
        assertInstanceOf(
                IllegalArgumentException.class, callInsideWorkflow(llm -> llm.query("Analyze this", "a", "b")));
    }

    /** A parameter whose JSON Binding serialization always fails. */
    @JsonbTypeSerializer(NonSerializableParam.Serializer.class)
    public static class NonSerializableParam {

        public static class Serializer implements JsonbSerializer<NonSerializableParam> {
            @Override
            public void serialize(NonSerializableParam obj, JsonGenerator generator, SerializationContext ctx) {
                throw new JsonbException("intentional serialization failure");
            }
        }
    }

    /**
     * A parameter JSON Binding cannot serialize throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void parameterSerializationFailureThrowsIllegalArgumentException() {
        assertInstanceOf(
                IllegalArgumentException.class,
                callInsideWorkflow(llm -> llm.query("process {}", new NonSerializableParam())));
    }

    /**
     * A parameter JSON Binding cannot serialize on the typed varargs overload
     * throws {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void parameterSerializationFailureOnTypedOverloadThrowsIllegalArgumentException() {
        assertInstanceOf(
                IllegalArgumentException.class,
                callInsideWorkflow(llm -> llm.query("process {}", PersonFixture.class, new NonSerializableParam())));
    }

    /**
     * A structured-context parameter JSON Binding cannot serialize throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void structuredContextSerializationFailureThrowsIllegalArgumentException() {
        assertInstanceOf(
                IllegalArgumentException.class,
                callInsideWorkflow(llm -> llm.query("process", new NonSerializableParam())));
    }

    /**
     * A structured-context parameter JSON Binding cannot serialize on the typed
     * varargs overload throws {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void structuredContextSerializationFailureOnTypedOverloadThrowsIllegalArgumentException() {
        assertInstanceOf(
                IllegalArgumentException.class,
                callInsideWorkflow(llm -> llm.query("process", PersonFixture.class, new NonSerializableParam())));
    }

    /**
     * Unwrapping to a type the facade cannot be unwrapped to throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code vendor-specific-access}.
     */
    @Test
    public void unwrapToIncompatibleTypeThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideWorkflow(llm -> llm.unwrap(String.class)));
    }

    /**
     * {@code unwrap(Object.class)} returns the underlying implementation.
     *
     * <p>Specification section {@code vendor-specific-access}.
     */
    @Test
    public void unwrapToCompatibleTypeReturnsImplementation() {
        assertNotNull(callInsideWorkflow(llm -> llm.unwrap(Object.class)));
    }

    /**
     * {@code {}} placeholders are substituted in declaration order with the
     * text of each parameter, so a string parameter arrives without JSON
     * quotes.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void positionalPlaceholdersSubstitutedInOrder() {
        assertEquals("Hello Alice and Bob", callInsideWorkflow(llm -> llm.query("Hello {} and {}", "Alice", "Bob")));
    }

    /**
     * A parameter that JSON Binding maps to a JSON string is substituted as
     * that string's text, not as its {@code toString()} and not quoted. An
     * enum arrives as its name.
     *
     * <p>Specification section {@code llm-interface}.
     */
    @Test
    public void jsonStringParameterSubstitutedAsPlainText() {
        assertEquals("Priority: HIGH", callInsideWorkflow(llm -> llm.query("Priority: {}", PriorityFixture.HIGH)));
    }

    /**
     * A string parameter's text is the string itself, so quotes and line breaks
     * in it reach the model as they are rather than escaped.
     *
     * <p>Specification section {@code llm-interface}.
     */
    @Test
    public void stringParameterIsNotEscaped() {
        assertEquals(
                "Say: He said \"hi\"\nthen left",
                callInsideWorkflow(llm -> llm.query("Say: {}", "He said \"hi\"\nthen left")));
    }

    /**
     * Look-alike tokens ({@code {name}}, {@code { }}) are literal prompt text,
     * not placeholders.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void lookAlikeTokensAreNotPlaceholders() {
        assertEquals(
                "{name} and { } stay literal",
                callInsideWorkflow(llm -> llm.query("{name} and { } stay literal", new Object[0])));
    }

    /**
     * A prompt with no placeholder accepts one parameter, and the prompt
     * reaches the model unchanged with the parameter's text, here its JSON
     * Binding serialization, as structured context.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void noPlaceholderSendsSingleParamAsStructuredContext() {
        PersonFixture person = new PersonFixture("Alice", 30);
        String rendered = assertInstanceOf(String.class, callInsideWorkflow(llm -> llm.query("Analyze this", person)));

        assertTrue(rendered.startsWith("Analyze this\n"), rendered);
        assertEquals(person, fromJson(rendered.substring("Analyze this\n".length()), PersonFixture.class));
    }

    /**
     * A string passed as structured context reaches the model as plain text.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void stringStructuredContextIsPlainText() {
        assertEquals("Summarize\nSome text", callInsideWorkflow(llm -> llm.query("Summarize", "Some text")));
    }

    /**
     * A domain object is rendered into the prompt as its JSON Binding
     * serialization.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void complexObjectSerializedViaJsonBinding() {
        PersonFixture person = new PersonFixture("Alice", 30);
        String rendered = assertInstanceOf(String.class, callInsideWorkflow(llm -> llm.query("{}", person)));

        assertEquals(person, fromJson(rendered, PersonFixture.class));
    }

    /**
     * A collection is rendered into the prompt as its JSON Binding
     * serialization, a JSON array, rather than its {@code toString()}.
     *
     * <p>Specification section {@code llm-interface}.
     */
    @Test
    public void collectionSerializedViaJsonBinding() {
        String rendered = assertInstanceOf(String.class, callInsideWorkflow(llm -> llm.query("{}", List.of("a", "b"))));

        assertEquals(List.of("a", "b"), fromJson(rendered, List.class));
    }

    /**
     * A typed response is deserialized from the model's JSON text with JSON
     * Binding.
     *
     * <p>Specification section {@code typed-responses}.
     */
    @Test
    public void typedResponseDeserializedViaJsonBinding() {
        assertEquals(
                new PersonFixture("Bob", 25),
                callInsideWorkflow(llm -> llm.query("{\"name\":\"Bob\",\"age\":25}", PersonFixture.class)));
    }

    /**
     * The typed varargs overload renders the parameters and deserializes the
     * model's JSON text. A string parameter's text carries no quotes, so the
     * template quotes its placeholder itself.
     *
     * <p>Specification section {@code typed-responses}.
     */
    @Test
    public void typedVarargsResponseDeserializedViaJsonBinding() {
        assertEquals(
                new PersonFixture("Bob", 25),
                callInsideWorkflow(llm -> llm.query("{\"name\":\"{}\",\"age\":{}}", PersonFixture.class, "Bob", 25)));
    }

    /**
     * A model failure surfaces as {@code LLMException}.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void serviceErrorPropagatesAsLlmException() {
        assertInstanceOf(LLMException.class, callInsideWorkflow(llm -> llm.query(TckPrompts.FAIL)));
    }

    /**
     * A model failure surfaces as {@code LLMException} on
     * {@code query(String, Class)}.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void serviceErrorOnTypedOverloadPropagatesAsLlmException() {
        assertInstanceOf(
                LLMException.class, callInsideWorkflow(llm -> llm.query(TckPrompts.FAIL, PersonFixture.class)));
    }

    /**
     * A model failure surfaces as {@code LLMException} on
     * {@code query(String, Object...)} when the rendered prompt fails.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void serviceErrorOnVarargsOverloadPropagatesAsLlmException() {
        assertInstanceOf(LLMException.class, callInsideWorkflow(llm -> llm.query("{} fails", TckPrompts.FAIL)));
    }

    /**
     * A model failure surfaces as {@code LLMException} on
     * {@code query(String, Class, Object...)} when the rendered prompt fails.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void serviceErrorOnTypedVarargsOverloadPropagatesAsLlmException() {
        assertInstanceOf(
                LLMException.class,
                callInsideWorkflow(llm -> llm.query("{} fails", PersonFixture.class, TckPrompts.FAIL)));
    }

    /**
     * A response that cannot be deserialized to the requested type surfaces as
     * {@code LLMException}.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void typeConversionFailurePropagatesAsLlmException() {
        assertInstanceOf(LLMException.class, callInsideWorkflow(llm -> llm.query("not json", PersonFixture.class)));
    }

    /**
     * A response that cannot be deserialized on the typed varargs overload
     * surfaces as {@code LLMException}.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void typeConversionFailureOnTypedVarargsOverloadPropagatesAsLlmException() {
        assertInstanceOf(
                LLMException.class, callInsideWorkflow(llm -> llm.query("not json {}", PersonFixture.class, "x")));
    }

    @Inject
    LargeLanguageModel facade;

    /**
     * The facade can be used outside a workflow context. A call made directly
     * from the test, with no workflow running, returns the rendered prompt.
     *
     * <p>Specification section {@code llm-as-cdi-bean}.
     */
    @Test
    public void facadeIsUsableOutsideWorkflowContext() {
        assertEquals("Hello Alice", facade.query("Hello {}", "Alice"));
    }

    @Inject
    Event<ConversationEvent> conversations;

    public record ConversationEvent(String payload) {}

    /**
     * Queries the model in its trigger and reads the conversation back in its
     * action, so a test can see which turns the workflow's conversation holds.
     */
    @Agent
    @ApplicationScoped
    public static class ConversationAgent {

        @Inject
        LargeLanguageModel llm;

        @Inject
        ExecutionTraceRecorder trace;

        @Trigger
        public void onEvent(@Observes ConversationEvent event) {
            trace.record(Phase.TRIGGER, "onEvent", event);
            llm.query("turn for {}", event.payload());
        }

        @Action
        public void execute(ConversationEvent event) {
            trace.record(Phase.ACTION, "execute", event, llm.query(TckPrompts.HISTORY));
        }
    }

    /**
     * Each workflow's conversation holds only its own turns. After two
     * sequential workflows, the history the model reports to the second
     * contains only the second's turn.
     *
     * <p>Specification section {@code llm-conversational-state}.
     */
    @Test
    public void conversationalStateIsolatedBetweenWorkflows() {
        trace.reset();
        conversations.fire(new ConversationEvent("workflow-1"));
        conversations.fire(new ConversationEvent("workflow-2"));

        assertEquals(List.of(Phase.TRIGGER, Phase.ACTION, Phase.TRIGGER, Phase.ACTION), trace.phases());
        assertEquals(
                List.of("turn for workflow-1", "turn for workflow-2"),
                trace.entries(Phase.ACTION).stream()
                        .map(entry -> entry.args()[1])
                        .toList());
    }

    private Object callInsideWorkflow(Function<LargeLanguageModel, Object> call) {
        trace.reset();
        calls.fire(new LlmCallEvent(call));
        return trace.entry(Phase.TRIGGER).args()[0];
    }

    private static <T> T fromJson(String json, Class<T> type) {
        return JsonbBuilder.create().fromJson(json, type);
    }
}
