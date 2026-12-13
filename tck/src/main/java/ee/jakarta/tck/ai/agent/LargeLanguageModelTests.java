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
 * Large language model integration (specification section <em>Large Language
 * Model Integration</em>). The tests call the implementation's own
 * {@link LargeLanguageModel} facade. During the run, the model behind it must
 * answer as the TCK Reference Guide's section "The model behind
 * LargeLanguageModel" specifies, under "TCK Test Requirements", recognizing
 * the tokens in {@link TckPrompts}.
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
                        Person.class,
                        Priority.class,
                        NonSerializableParam.class,
                        NonSerializableParam.Serializer.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    @Inject
    ExecutionTraceRecorder trace;

    @Inject
    Event<LlmCallEvent> calls;

    /** A structured value that round-trips through Jakarta JSON Binding. */
    public record Person(String name, int age) {}

    /**
     * Carries one call to make on the facade from inside an agent.
     *
     * @param call the call, given the agent's facade
     */
    public record LlmCallEvent(Function<LargeLanguageModel, Object> call) {}

    /**
     * Makes the call an {@link LlmCallEvent} carries on its facade and records
     * what the call returned or threw.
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
     * {@code {}} placeholders are substituted in declaration order with the
     * text of each parameter, so a string parameter arrives without JSON
     * quotes.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void positionalPlaceholdersSubstitutedInOrder() {
        assertEquals("Hello Alice and Bob", callInsideAgent(llm -> llm.query("Hello {} and {}", "Alice", "Bob")));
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
                callInsideAgent(llm -> llm.query("Say: {}", "He said \"hi\"\nthen left")));
    }

    /**
     * An enum whose {@code toString()} differs from its name, which JSON
     * Binding uses.
     */
    public enum Priority {
        HIGH;

        @Override
        public String toString() {
            return "High priority";
        }
    }

    /**
     * A parameter that JSON Binding maps to a JSON string is substituted as
     * that string's text, not as its {@code toString()} and not quoted. An enum
     * arrives as its name.
     *
     * <p>Specification section {@code llm-interface}.
     */
    @Test
    public void jsonStringParameterSubstitutedAsPlainText() {
        assertEquals("Priority: HIGH", callInsideAgent(llm -> llm.query("Priority: {}", Priority.HIGH)));
    }

    /**
     * A domain object is rendered into the prompt as its JSON Binding
     * serialization.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void complexObjectSerializedViaJsonBinding() {
        Person person = new Person("Alice", 30);
        String rendered = assertInstanceOf(String.class, callInsideAgent(llm -> llm.query("{}", person)));

        assertEquals(person, fromJson(rendered, Person.class));
    }

    /**
     * A collection is rendered into the prompt as its JSON Binding
     * serialization, a JSON array, rather than its {@code toString()}.
     *
     * <p>Specification section {@code llm-interface}.
     */
    @Test
    public void collectionSerializedViaJsonBinding() {
        String rendered = assertInstanceOf(String.class, callInsideAgent(llm -> llm.query("{}", List.of("a", "b"))));

        assertEquals(List.of("a", "b"), fromJson(rendered, List.class));
    }

    /**
     * Only the exact token {@code {}} is a placeholder. Other brace usage, such
     * as {@code {name}} or {@code { }}, remains literal prompt text while the
     * {@code {}} beside it is substituted.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void otherBracesAreLiteralPromptText() {
        assertEquals(
                "{name} and { } stay, x is substituted",
                callInsideAgent(llm -> llm.query("{name} and { } stay, {} is substituted", "x")));
    }

    /**
     * Passing more parameters than {@code {}} placeholders throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void arityMoreParamsThanPlaceholdersThrows() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query("one {} here", "a", "b")));
    }

    /**
     * Passing fewer parameters than {@code {}} placeholders throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void arityFewerParamsThanPlaceholdersThrows() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query("two {} and {}", "only")));
    }

    /**
     * Passing more parameters than {@code {}} placeholders on the typed varargs
     * overload throws {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void arityMismatchOnTypedVarargsOverloadThrows() {
        assertInstanceOf(
                IllegalArgumentException.class,
                callInsideAgent(llm -> llm.query("one {} here", Person.class, "a", "b")));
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
                callInsideAgent(llm -> llm.query("process {}", new NonSerializableParam())));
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
                callInsideAgent(llm -> llm.query("process {}", Person.class, new NonSerializableParam())));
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
        Person person = new Person("Alice", 30);
        String rendered = assertInstanceOf(String.class, callInsideAgent(llm -> llm.query("Analyze this", person)));

        assertTrue(rendered.startsWith("Analyze this\n"), rendered);
        assertEquals(person, fromJson(rendered.substring("Analyze this\n".length()), Person.class));
    }

    /**
     * A string passed as structured context reaches the model as plain text.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void stringStructuredContextIsPlainText() {
        assertEquals("Summarize\nSome text", callInsideAgent(llm -> llm.query("Summarize", "Some text")));
    }

    /**
     * A prompt with no placeholder given more than one parameter throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code prompt-construction}.
     */
    @Test
    public void noPlaceholderRejectsMultipleParams() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query("Analyze this", "a", "b")));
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
                callInsideAgent(llm -> llm.query("process", new NonSerializableParam())));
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
                callInsideAgent(llm -> llm.query("process", Person.class, new NonSerializableParam())));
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
                new Person("Bob", 25),
                callInsideAgent(llm -> llm.query("{\"name\":\"Bob\",\"age\":25}", Person.class)));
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
                new Person("Bob", 25),
                callInsideAgent(llm -> llm.query("{\"name\":\"{}\",\"age\":{}}", Person.class, "Bob", 25)));
    }

    /**
     * A response that cannot be deserialized to the requested type surfaces as
     * {@code LLMException}.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void typeConversionFailurePropagatesAsLlmException() {
        assertInstanceOf(LLMException.class, callInsideAgent(llm -> llm.query("not json", Person.class)));
    }

    /**
     * A response that cannot be deserialized on the typed varargs overload
     * surfaces as {@code LLMException}.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void typeConversionFailureOnTypedVarargsOverloadPropagatesAsLlmException() {
        assertInstanceOf(LLMException.class, callInsideAgent(llm -> llm.query("not json {}", Person.class, "x")));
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
     * A workflow's conversation ends with the workflow. A second workflow,
     * started after the first has ended on the same thread and through the same
     * agent instance, has a conversation holding only its own turn.
     *
     * <p>Specification section {@code llm-conversational-state}.
     */
    @Test
    public void conversationEndsWithItsWorkflow() {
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

    /**
     * A null prompt on {@code query(String)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullPromptThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query(null)));
    }

    /**
     * A null prompt on {@code query(String, Object...)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullPromptWithParamsThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query(null, "x")));
    }

    /**
     * A null prompt on {@code query(String, Class)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullPromptOnTypedOverloadThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query(null, Person.class)));
    }

    /**
     * A null result type on {@code query(String, Class)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullResultTypeThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query("p", (Class<?>) null)));
    }

    /**
     * A null prompt on {@code query(String, Class, Object...)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullPromptOnTypedVarargsOverloadThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query(null, Person.class, "x")));
    }

    /**
     * A null result type on {@code query(String, Class, Object...)} throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code exceptions}.
     */
    @Test
    public void nullResultTypeOnTypedVarargsOverloadThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.query("p", (Class<?>) null, "x")));
    }

    /**
     * A model failure surfaces as {@code LLMException}.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void serviceErrorPropagatesAsLlmException() {
        assertInstanceOf(LLMException.class, callInsideAgent(llm -> llm.query(TckPrompts.FAIL)));
    }

    /**
     * A model failure surfaces as {@code LLMException} on
     * {@code query(String, Class)}.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void serviceErrorOnTypedOverloadPropagatesAsLlmException() {
        assertInstanceOf(LLMException.class, callInsideAgent(llm -> llm.query(TckPrompts.FAIL, Person.class)));
    }

    /**
     * A model failure surfaces as {@code LLMException} on
     * {@code query(String, Object...)} when the rendered prompt fails.
     *
     * <p>Specification section {@code llm-exception}.
     */
    @Test
    public void serviceErrorOnVarargsOverloadPropagatesAsLlmException() {
        assertInstanceOf(LLMException.class, callInsideAgent(llm -> llm.query("{} fails", TckPrompts.FAIL)));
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
                LLMException.class, callInsideAgent(llm -> llm.query("{} fails", Person.class, TckPrompts.FAIL)));
    }

    /**
     * {@code unwrap(Object.class)} returns the underlying implementation.
     *
     * <p>Specification section {@code vendor-specific-access}.
     */
    @Test
    public void unwrapToCompatibleTypeReturnsImplementation() {
        assertNotNull(callInsideAgent(llm -> llm.unwrap(Object.class)));
    }

    /**
     * Unwrapping to a type the facade cannot be unwrapped to throws
     * {@code IllegalArgumentException}.
     *
     * <p>Specification section {@code vendor-specific-access}.
     */
    @Test
    public void unwrapToIncompatibleTypeThrowsIllegalArgumentException() {
        assertInstanceOf(IllegalArgumentException.class, callInsideAgent(llm -> llm.unwrap(String.class)));
    }

    @Inject
    LargeLanguageModel facade;

    /**
     * The facade can be used outside an agent. A call made directly from the
     * test returns the rendered prompt.
     *
     * <p>Specification section {@code llm-as-cdi-bean}.
     */
    @Test
    public void facadeIsUsableOutsideAgent() {
        assertEquals("Hello Alice", facade.query("Hello {}", "Alice"));
    }

    private Object callInsideAgent(Function<LargeLanguageModel, Object> call) {
        trace.reset();
        calls.fire(new LlmCallEvent(call));
        return trace.entry(Phase.TRIGGER).args()[0];
    }

    private static <T> T fromJson(String json, Class<T> type) {
        return JsonbBuilder.create().fromJson(json, type);
    }
}
