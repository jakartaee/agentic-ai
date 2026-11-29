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
package jakarta.ai.agent;

import jakarta.enterprise.context.NormalScope;
import jakarta.enterprise.util.AnnotationLiteral;

import java.lang.annotation.Documented;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * Defines a workflow-scoped CDI context.
 * <p>
 * A workflow scope is active during the execution of an agent's workflow,
 * spanning trigger, decision, action, and outcome phases, and any exception
 * handler. An agent in this scope is created when the workflow starts and
 * destroyed when it completes.
 * <p>
 * This scope is particularly useful for sharing state across different phases
 * of a workflow execution without requiring explicit parameter passing.
 *
 * <h2>Example Usage</h2>
 * <pre>{@code
 * @Agent
 * @WorkflowScoped   // the default; shown for clarity
 * public class DocumentationAgent {
 *
 *     @Inject
 *     private LargeLanguageModel llm;
 *
 *     // One instance per workflow, so a field set in one phase
 *     // is still there in the next
 *     private Analysis analysis;
 *
 *     @Trigger
 *     public void onPullRequest(PullRequest pr) {
 *     }
 *
 *     @Decision
 *     public boolean needsDocumentation(PullRequest pr) {
 *         analysis = llm.query("Does this pull request need documentation? {}",
 *                 Analysis.class, pr);
 *         return analysis.needed();
 *     }
 *
 *     @Action
 *     public void writeDocumentation(PullRequest pr) {
 *         // analysis from the decision is available here
 *     }
 * }
 * }</pre>
 *
 * @see Agent
 *
 * @since 1.0
 */
@Target({TYPE, METHOD, FIELD})
@Retention(RUNTIME)
@Documented
@NormalScope
@Inherited
public @interface WorkflowScoped {

    /**
     * Supports inline instantiation of the WorkflowScoped annotation.
     */
    public static final class Literal extends AnnotationLiteral<WorkflowScoped> {
        /** The {@code WorkflowScoped} literal. */
        public static final Literal INSTANCE = new Literal();

        private static final long serialVersionUID = 1L;

        /**
         * Creates the singleton literal instance.
         */
        private Literal() {}
    }
}
