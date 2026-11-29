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

import jakarta.ai.agent.Action;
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
 * Mixing explicitly ordered and unordered {@code @Action}/{@code @Decision}
 * methods must be rejected at deployment time (<em>Consistency
 * Requirement</em>).
 */
@ExtendWith(ArquillianExtension.class)
public class ExecutionOrderMixedOrderingTests {

    @Deployment
    @ShouldThrowException(DeploymentException.class)
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "executionorder-mixedordering.war")
                .addClasses(
                        ExecutionOrderMixedOrderingTests.class, MixedOrderingAgent.class, DeploymentErrorEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    public record DeploymentErrorEvent(String payload) {}

    /**
     * One {@code @Action} declares an explicit {@code order} and the other
     * declares none.
     */
    @Agent
    @ApplicationScoped
    public static class MixedOrderingAgent {

        @Trigger
        public void onEvent(@Observes DeploymentErrorEvent event) {}

        @Action(order = 1)
        public void ordered() {}

        @Action
        public void unordered() {}
    }

    /**
     * Mixing explicitly ordered and unordered {@code @Action}/{@code @Decision}
     * methods is a deployment error.
     *
     * <p>Specification section {@code consistency-requirement}.
     */
    @Test
    public void mixedOrderingIsRejected() {
        // Verified by @ShouldThrowException on the deployment.
    }
}
