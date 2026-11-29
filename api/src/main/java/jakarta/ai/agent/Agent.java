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

import jakarta.enterprise.inject.Stereotype;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares a class as an AI agent.
 * <p>
 * An agent is a CDI bean that encapsulates autonomous, goal-driven behavior.
 * The agent's lifecycle, workflow, and actions are fully defined using
 * additional annotations.
 * <p>
 * {@code @Agent} is a CDI stereotype. It declares {@link WorkflowScoped} as the
 * default scope, which applies when the agent declares no scope of its own.
 * Agents support two scopes, {@link WorkflowScoped} and
 * {@code @ApplicationScoped}.
 * <p>
 * A workflow context will still be created for each workflow execution even
 * when the agent is @ApplicationScoped, beginning with a trigger and in most
 * cases ending with an outcome.
 * Any conversational state maintained by injected
 * {@link LargeLanguageModel} implementations is expected to follow this
 * workflow context lifecycle.
 * </p>
 *
 * @since 1.0
 */
@Stereotype
@WorkflowScoped
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface Agent {

    /**
     * The agent's name.
     * <p>
     * If not specified, the simple class name with the first letter lowercased
     * will be used as a default (e.g., {@code MyAgent} becomes
     * {@code myAgent}).
     *
     * @return the configured agent name, or an empty string to use the default
     * derived name
     */
    String name() default "";

    /**
     * The agent's description.
     * <p>
     * Used for documentation and discovery purposes.
     *
     * @return the agent description, or an empty string if none is provided
     */
    String description() default "";
}
