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

import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.spi.DeploymentException;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.container.test.api.ShouldThrowException;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.EmptyAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * An agent that inherits a {@code @Trigger} method and declares another must
 * be rejected at deployment time (<em>@Trigger cardinality</em>), because an
 * inherited phase method counts as if declared on the agent itself.
 */
@ExtendWith(ArquillianExtension.class)
public class TriggerCardinalityInheritedTests {

    @Deployment
    @ShouldThrowException(DeploymentException.class)
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "triggercardinality-inherited.war")
                .addClasses(
                        TriggerCardinalityInheritedTests.class,
                        BaseTriggerAgent.class,
                        InheritedTriggerAgent.class,
                        FirstTriggerEvent.class,
                        SecondTriggerEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    public record FirstTriggerEvent(String payload) {}

    public record SecondTriggerEvent(String payload) {}

    /** Superclass, not itself an {@code @Agent}, that declares a trigger. */
    public static class BaseTriggerAgent {

        @Trigger
        public void onFirst(@Observes FirstTriggerEvent event) {}
    }

    /** Inherits one trigger and declares a second. */
    @Agent
    @ApplicationScoped
    public static class InheritedTriggerAgent extends BaseTriggerAgent {

        @Trigger
        public void onSecond(@Observes SecondTriggerEvent event) {}
    }

    /**
     * An agent that inherits a {@code @Trigger} method and declares another has
     * more than one trigger, which is a deployment error.
     *
     * <p>Specification sections {@code trigger-cardinality} and
     * {@code inherited-methods}.
     */
    @Test
    public void inheritedAndDeclaredTriggersAreRejected() {
        // Verified by @ShouldThrowException on the deployment.
    }
}
