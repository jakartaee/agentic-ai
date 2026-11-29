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

import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Runs several workflows at the same time and collects what each of them
 * observed, so a test can check that concurrent workflows stay isolated from
 * one another.
 *
 * <p>{@link #run(int, Consumer)} starts every workflow from its own thread,
 * each with a name unique to the run. A phase of the workflow calls
 * {@link #awaitAll()} to wait until every workflow of the run has reached the
 * same point, so all of them are in progress at once, and later calls
 * {@link #record(String, Object)} with its workflow's name and whatever it
 * observed. The test then reads the observations back with
 * {@link #observations(Class)} and compares each with the workflow that
 * recorded it. A rendezvous that times out, which is what happens when an
 * implementation runs the workflows one after another, and a workflow that
 * records more than once are both reported by {@link #failures()}.
 */
@ApplicationScoped
public class ConcurrencyCoordinator {

    private static final long AWAIT_TIMEOUT_SECONDS = 30;

    private static final long RUN_TIMEOUT_SECONDS = 60;

    private final List<String> failures = new CopyOnWriteArrayList<>();

    private final Map<String, Object> observations = new ConcurrentHashMap<>();

    private volatile CyclicBarrier barrier;

    /**
     * Starts the given number of workflows concurrently and returns once every
     * start has returned. Each workflow is named {@code wf-0}, {@code wf-1} and
     * so on, and the start is passed that name, typically to put it in the
     * event that triggers the workflow. The observations and failures of any
     * earlier run are discarded first.
     *
     * @param workflows the number of workflows to start
     * @param start starts one workflow with the given name
     */
    public void run(int workflows, Consumer<String> start)
            throws InterruptedException, ExecutionException, TimeoutException {
        barrier = new CyclicBarrier(workflows);
        failures.clear();
        observations.clear();
        ExecutorService pool = Executors.newFixedThreadPool(workflows);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < workflows; i++) {
                String name = "wf-" + i;
                futures.add(pool.submit(() -> start.accept(name)));
            }
            for (Future<?> future : futures) {
                future.get(RUN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Blocks until every workflow of the current run has reached this point. A
     * timeout or a broken rendezvous is reported as a failure rather than
     * thrown, so the workflow carries on.
     */
    public void awaitAll() {
        CyclicBarrier current = barrier;
        if (current == null) {
            return;
        }
        try {
            current.await(AWAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failures.add("Interrupted while awaiting the other workflows");
        } catch (BrokenBarrierException | TimeoutException e) {
            failures.add("Not every workflow reached the rendezvous: " + e);
        }
    }

    /**
     * Records what one workflow observed.
     *
     * @param workflow the name the workflow was started with
     * @param observation what the workflow observed
     */
    public void record(String workflow, Object observation) {
        if (observations.putIfAbsent(workflow, observation) != null) {
            failures.add("Workflow " + workflow + " recorded more than once");
        }
    }

    /**
     * What each workflow of the current run recorded, keyed by the workflow's
     * name and sorted by it.
     *
     * @param type the type of the recorded observations
     */
    public <T> Map<String, T> observations(Class<T> type) {
        Map<String, T> typed = new LinkedHashMap<>();
        observations.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> typed.put(entry.getKey(), type.cast(entry.getValue())));
        return typed;
    }

    /**
     * A description of every failed rendezvous and repeated record of the
     * current run, empty when there was none.
     */
    public List<String> failures() {
        return List.copyOf(failures);
    }
}
