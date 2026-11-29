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
 * An agent with more than one {@code @Outcome} method must be rejected at
 * deployment time (<em>@Outcome cardinality</em>).
 */
@ExtendWith(ArquillianExtension.class)
public class DeploymentErrorTwoOutcomeTests {

    @Deployment
    @ShouldThrowException(DeploymentException.class)
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "deployerror-twooutcome.war")
                .addClasses(DeploymentErrorTwoOutcomeTests.class, TwoOutcomeAgent.class, DeploymentErrorEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    public record DeploymentErrorEvent(String payload) {}

    @Agent
    @ApplicationScoped
    public static class TwoOutcomeAgent {

        @Trigger
        public void onEvent(@Observes DeploymentErrorEvent event) {}

        @Outcome
        public void firstOutcome() {}

        @Outcome
        public void secondOutcome() {}
    }

    /**
     * An agent declaring more than one {@code @Outcome} method is a deployment
     * error.
     *
     * <p>Specification section {@code outcome-cardinality}.
     */
    @Test
    public void multipleOutcomesAreRejected() {
        // Verified by @ShouldThrowException on the deployment.
    }
}
