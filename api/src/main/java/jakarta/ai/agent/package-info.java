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

/**
 * Jakarta Agentic AI - API for building autonomous agents.
 *
 * <p>This package provides the fundamental APIs for developing agents that
 * can perceive, reason, decide, and act autonomously within a Jakarta EE
 * environment. Agents are CDI-managed beans that encapsulate goal-driven
 * behavior using a structured workflow model with well-defined lifecycle
 * phases.
 *
 * <h2>Core Components</h2>
 *
 * <h3>Agent Annotations</h3>
 * <ul>
 *   <li>{@link jakarta.ai.agent.Agent @Agent} - Marks a class as an agent</li>
 *   <li>{@link jakarta.ai.agent.Trigger @Trigger} - Marks a workflow trigger
 *       method</li>
 *   <li>{@link jakarta.ai.agent.Decision @Decision} - Marks a decision point in
 *       the workflow</li>
 *   <li>{@link jakarta.ai.agent.Action @Action} - Marks an action execution
 *       step</li>
 *   <li>{@link jakarta.ai.agent.Outcome @Outcome} - Marks the workflow outcome
 *       phase</li>
 *   <li>{@link jakarta.ai.agent.OnException @OnException} - Marks an exception
 *       handler</li>
 * </ul>
 *
 * <h3>Core Interfaces</h3>
 * <ul>
 *   <li>{@link jakarta.ai.agent.LargeLanguageModel} - Facade for LLM
 *       operations</li>
 * </ul>
 *
 * <h3>CDI Integration</h3>
 * <ul>
 *   <li>{@link jakarta.ai.agent.WorkflowScoped @WorkflowScoped} - Custom CDI
 *       scope for workflow lifecycle</li>
 * </ul>
 *
 * <h3>Data Models</h3>
 * <ul>
 *   <li>{@link jakarta.ai.agent.Result} - Standardized decision outcome
 *       record</li>
 *   <li>{@link jakarta.ai.agent.LLMException} - Runtime exception for LLM
 *       operation failures</li>
 * </ul>
 *
 * <h2>Workflow Execution Model</h2>
 *
 * <p>An agent workflow is flexible and begins with a required trigger,
 * followed by any combination of optional decision and action phases.
 * Workflows support simple linear execution currently, with potential for
 * more complex dynamic conditional branching in future versions.
 *
 * <h3>Workflow Phases</h3>
 * <ol>
 *   <li><strong>Trigger Phase (required)</strong> - Exactly one
 *       {@link jakarta.ai.agent.Trigger @Trigger} method is invoked when
 *       a CDI event matching its parameters is fired. This initiates the
 *       workflow.
 *       Triggers support two return patterns:
 *       <ul>
 *         <li>void - Performs initialization with side effects only</li>
 *         <li>Domain Object - Returns an object available for injection in
 *             subsequent phases</li>
 *       </ul>
 *   </li>
 *   <li><strong>Decision Phases (optional)</strong> - Zero or more
 *       {@link jakarta.ai.agent.Decision @Decision} methods
 *       analyze the workflow state and determine whether to proceed.
 *       They support three return patterns:
 *       <ul>
 *         <li>Boolean - {@code true} to proceed, {@code false} to
 *             terminate</li>
 *         <li>{@link jakarta.ai.agent.Result} - Success flag with optional
 *             details</li>
 *         <li>Object - Non-null to proceed (object available for injection),
 *             null to terminate</li>
 *       </ul>
 *   </li>
 *   <li><strong>Action Phases (optional)</strong> - Zero or more
 *       {@link jakarta.ai.agent.Action @Action} methods execute operations
 *       as part of the workflow. Actions can execute independently or based
 *       on prior decisions.
 *       Actions support two return patterns:
 *       <ul>
 *         <li>void - Performs side effects only (e.g., alerts, database
 *             updates)</li>
 *         <li>Domain Object - Returns an object available for injection
 *             in subsequent workflow methods</li>
 *       </ul>
 *   </li>
 *   <li><strong>Outcome Phase (optional)</strong> - Zero or one
 *       {@link jakarta.ai.agent.Outcome @Outcome} method handles finalization,
 *       state persistence, and downstream notifications. Must return void.</li>
 *   <li><strong>Exception Handling (optional)</strong> - Zero or more
 *       {@link jakarta.ai.agent.OnException @OnException}
 *       methods handle exceptions throughout the workflow lifecycle. Handler
 *       returns normally to continue workflow (after recovery), or re-throws
 *       exception to stop workflow.</li>
 * </ol>
 *
 * <h3>Flexible Composition</h3>
 * <p>Decisions and actions can be intermixed in any sequence, allowing
 * patterns such as:
 * <ul>
 *   <li>Trigger + Action (simple execution without decisions)</li>
 *   <li>Trigger + multiple Actions (sequential processing)</li>
 *   <li>Trigger + Decision + Action (conditional execution)</li>
 *   <li>Trigger + Decision + Action + Decision + Action
 *   (complex branching)</li>
 * </ul>
 * <p>Decisions and actions run in the order given by
 * {@link jakarta.annotation.Priority @Priority} on the method, otherwise by
 * their {@code order} attribute, and otherwise in source declaration order.
 * An agent must use one scheme for all of its decisions and actions; see
 * {@link Action @Action} for the rules.
 *
 * <h2>Usage Example</h2>
 *
 * <pre>{@code
 * import jakarta.ai.agent.*;
 * import jakarta.inject.Inject;
 *
 * @Agent(name = "ExampleAgent", description = "An example autonomous agent")
 * public class ExampleAgent {
 *
 *     @Inject
 *     private LargeLanguageModel llm;
 *
 *     @Trigger
 *     public void onEvent(MyEvent event) {
 *         // Triggered by CDI event
 *     }
 *
 *     @Decision
 *     public boolean shouldProceed(MyEvent event) {
 *         String analysis = llm.query("Should we process this event?", event);
 *         return analysis.contains("yes");
 *     }
 *
 *     @Action
 *     public void executeAction(MyEvent event) {
 *         // Perform the action with side effects
 *         notifySystem(event);
 *     }
 *
 *     @Outcome
 *     public void recordOutcome(MyEvent event) {
 *         // Finalize and persist results
 *     }
 * }
 * }</pre>
 *
 * <h2>CDI Integration</h2>
 *
 * <p>Agents are CDI-managed beans that integrate seamlessly with Jakarta EE:
 *
 * <ul>
 *   <li>Dependency injection of other CDI beans</li>
 *   <li>Custom {@link jakarta.ai.agent.WorkflowScoped @WorkflowScoped}
 *       scope for workflow-level lifecycle</li>
 *   <li>CDI event observation</li>
 *   <li>Interceptor support for cross-cutting concerns</li>
 * </ul>
 *
 * <h2>Large Language Model Integration</h2>
 *
 * <p>The {@link jakarta.ai.agent.LargeLanguageModel} interface provides
 * a minimal, type-converting facade for LLM operations. Implementations
 * can support:
 *
 * <ul>
 *   <li>Parameterized text prompts with structured context objects</li>
 *   <li>String and domain object returns</li>
 *   <li>Unwrapping for vendor-specific features</li>
 * </ul>
 *
 * <p>LLM operations may throw:
 * <ul>
 *   <li>{@link java.lang.IllegalArgumentException} - For null or
 *       invalid parameters, or serialization failures on input parameters</li>
 *   <li>{@link jakarta.ai.agent.LLMException} - Runtime exception
 *       for LLM service failures (communication errors, rate limiting,
 *       timeouts, invalid responses) or response deserialization failures</li>
 * </ul>
 *
 * <p>These exceptions can be handled with try-catch blocks or
 * {@link jakarta.ai.agent.OnException @OnException}
 * methods for workflow-level error handling.
 *
 * <h2>Parameter Injection</h2>
 *
 * <p>Workflow methods automatically receive parameters based on type
 * resolution:
 *
 * <ul>
 *   <li>Trigger event objects - From the workflow trigger</li>
 *   <li>Decision results - Objects returned from
 *       {@link jakarta.ai.agent.Decision @Decision} methods</li>
 *   <li>Action results - Objects returned from
 *       {@link jakarta.ai.agent.Action @Action} methods</li>
 *   <li>{@link jakarta.ai.agent.LargeLanguageModel} - Injected LLM facade</li>
 *   <li>Any CDI injectable dependencies - Standard Jakarta EE beans and
 *       resources</li>
 * </ul>
 *
 * @see jakarta.ai.agent.Agent
 * @see jakarta.ai.agent.Trigger
 * @see jakarta.ai.agent.Decision
 * @see jakarta.ai.agent.Action
 * @see jakarta.ai.agent.Outcome
 * @see jakarta.ai.agent.LargeLanguageModel
 * @see jakarta.ai.agent.WorkflowScoped
 *
 * @since 1.0
 */
package jakarta.ai.agent;
