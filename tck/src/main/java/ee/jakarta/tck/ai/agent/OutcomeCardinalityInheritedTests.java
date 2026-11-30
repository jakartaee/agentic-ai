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
import jakarta.ai.agent.Outcome;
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
 * An agent that inherits an {@code @Outcome} method and declares another must
 * be rejected at deployment time (<em>@Outcome cardinality</em>), because an
 * inherited phase method counts as if declared on the agent itself.
 */
@ExtendWith(ArquillianExtension.class)
public class OutcomeCardinalityInheritedTests {

    @Deployment
    @ShouldThrowException(DeploymentException.class)
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "outcomecardinality-inherited.war")
                .addClasses(
                        OutcomeCardinalityInheritedTests.class,
                        BaseOutcomeAgent.class,
                        InheritedOutcomeAgent.class,
                        TriggerEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    public record TriggerEvent(String payload) {}

    /** Superclass, not itself an {@code @Agent}, that declares an outcome. */
    public static class BaseOutcomeAgent {

        @Outcome
        public void firstOutcome() {}
    }

    /** Inherits one outcome and declares a second. */
    @Agent
    @ApplicationScoped
    public static class InheritedOutcomeAgent extends BaseOutcomeAgent {

        @Trigger
        public void onEvent(@Observes TriggerEvent event) {}

        @Outcome
        public void secondOutcome() {}
    }

    /**
     * An agent that inherits an {@code @Outcome} method and declares another
     * has more than one outcome, which is a deployment error.
     *
     * <p>Specification sections {@code outcome-cardinality} and
     * {@code inherited-methods}.
     */
    @Test
    public void inheritedAndDeclaredOutcomesAreRejected() {
        // Verified by @ShouldThrowException on the deployment.
    }
}
