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
package ee.jakarta.tck.ai.agent.framework;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Unit tests for {@link ConcurrencyCoordinator}.
 *
 * <p>These exercise the TCK's own concurrency harness, not the specification.
 * They confirm that the coordinator's rendezvous holds every workflow until all
 * have arrived and that what each workflow records comes back under its name,
 * so the concurrency tests are trustworthy when an implementation runs
 * them.</p>
 */
public class ConcurrencyCoordinatorTests {

    private static final int WORKFLOWS = 8;

    /**
     * Simulates correctly isolated {@code @WorkflowScoped} instances. Each
     * thread keeps its own name across the rendezvous, so every observation
     * matches the workflow that recorded it.
     */
    @Test
    void eachWorkflowsObservationIsRecordedUnderItsName() throws Exception {
        ConcurrencyCoordinator coordinator = new ConcurrencyCoordinator();

        coordinator.run(WORKFLOWS, name -> {
            String isolated = name;
            coordinator.awaitAll();
            coordinator.record(name, isolated);
        });

        assertEquals(List.of(), coordinator.failures());
        Map<String, String> observed = coordinator.observations(String.class);
        assertEquals(WORKFLOWS, observed.size());
        observed.forEach((name, observation) -> assertEquals(name, observation));
    }

    /**
     * Simulates a thread-unsafe shared instance. Every thread writes to one
     * holder before the rendezvous and reads it back after, so all but the last
     * writer observe another workflow's name.
     */
    @Test
    void stateSharedAcrossTheRendezvousLeaksIntoOtherWorkflows() throws Exception {
        ConcurrencyCoordinator coordinator = new ConcurrencyCoordinator();
        AtomicReference<String> shared = new AtomicReference<>();

        coordinator.run(WORKFLOWS, name -> {
            shared.set(name);
            coordinator.awaitAll();
            coordinator.record(name, shared.get());
        });

        assertEquals(List.of(), coordinator.failures());
        long leaked = coordinator.observations(String.class).entrySet().stream()
                .filter(entry -> !entry.getKey().equals(entry.getValue()))
                .count();
        assertEquals(WORKFLOWS - 1, leaked);
    }

    /**
     * A workflow that records twice is reported, because an implementation may
     * have run it twice.
     */
    @Test
    void recordingTwiceIsAFailure() throws Exception {
        ConcurrencyCoordinator coordinator = new ConcurrencyCoordinator();

        coordinator.run(1, name -> {
            coordinator.record(name, "first");
            coordinator.record(name, "second");
        });

        assertNotEquals(List.of(), coordinator.failures());
        assertEquals(Map.of("wf-0", "first"), coordinator.observations(String.class));
    }
}
