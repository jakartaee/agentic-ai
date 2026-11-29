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
import jakarta.annotation.Priority;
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
 * Mixing a {@code @Priority}-ordered {@code @Action}/{@code @Decision} method
 * with an unordered one must be rejected at deployment time (<em>Consistency
 * Requirement</em>), exactly as mixing {@code order} with unordered methods is.
 */
@ExtendWith(ArquillianExtension.class)
public class ExecutionOrderMixedPriorityTests {

    @Deployment
    @ShouldThrowException(DeploymentException.class)
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "executionorder-mixedpriority.war")
                .addClasses(
                        ExecutionOrderMixedPriorityTests.class, MixedPriorityAgent.class, DeploymentErrorEvent.class)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml");
    }

    public record DeploymentErrorEvent(String payload) {}

    /**
     * One {@code @Action} declares {@code @Priority} and the other declares
     * neither {@code @Priority} nor {@code order}.
     */
    @Agent
    @ApplicationScoped
    public static class MixedPriorityAgent {

        @Trigger
        public void onEvent(@Observes DeploymentErrorEvent event) {}

        @Action
        @Priority(1)
        public void prioritized() {}

        @Action
        public void unordered() {}
    }

    /**
     * Mixing a {@code @Priority}-ordered method with an unordered one is a
     * deployment error, the same rule as for order.
     *
     * <p>Specification section {@code consistency-requirement}.
     */
    @Test
    public void mixedPriorityIsRejected() {
        // Verified by @ShouldThrowException on the deployment.
    }
}
