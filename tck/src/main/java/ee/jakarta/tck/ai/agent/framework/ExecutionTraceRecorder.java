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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Records every phase invocation of a workflow, so a test can check which
 * phases ran, in what order, and with which arguments. It also records agent
 * methods that are not phases, such as a general observer, when a test needs
 * to see them run.
 */
@ApplicationScoped
public class ExecutionTraceRecorder {

    /** The workflow phase an agent method belongs to. */
    public enum Phase {
        TRIGGER,
        DECISION,
        ACTION,
        OUTCOME,
        ON_EXCEPTION
    }

    /**
     * One recorded invocation, holding the phase, the method that ran and the
     * arguments it received. The phase is {@code null} for a method that is
     * not a phase.
     */
    public record TraceEntry(Phase phase, String methodName, Object[] args) {}

    private final List<TraceEntry> entries = new CopyOnWriteArrayList<>();

    /**
     * Records that the named method of the given phase ran with the given
     * arguments.
     */
    public void record(Phase phase, String methodName, Object... args) {
        entries.add(new TraceEntry(phase, methodName, args));
    }

    /**
     * Records that the named method, which is not a phase, ran with the given
     * arguments. Its entry appears in {@link #methodNames()} but not in
     * {@link #phases()}.
     */
    public void record(String methodName, Object... args) {
        entries.add(new TraceEntry(null, methodName, args));
    }

    /**
     * The recorded entries of the given phase, in the order they were recorded.
     */
    public List<TraceEntry> entries(Phase phase) {
        return entries.stream().filter(entry -> entry.phase() == phase).toList();
    }

    /**
     * The first recorded entry of the given phase.
     *
     * @throws AssertionError if no entry of that phase was recorded
     */
    public TraceEntry entry(Phase phase) {
        return entries.stream()
                .filter(entry -> entry.phase() == phase)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + phase + " entry was recorded. The trace is " + phases()));
    }

    /**
     * The first recorded entry of the named method, for when several agents
     * record the same phase.
     *
     * @throws AssertionError if the method recorded no entry
     */
    public TraceEntry entry(String methodName) {
        return entries.stream()
                .filter(entry -> entry.methodName().equals(methodName))
                .findFirst()
                .orElseThrow(() ->
                        new AssertionError("No " + methodName + " entry was recorded. The trace is " + methodNames()));
    }

    /** The phases that ran, in the order they were recorded. */
    public List<Phase> phases() {
        return entries.stream()
                .map(TraceEntry::phase)
                .filter(phase -> phase != null)
                .toList();
    }

    /**
     * The argument at the given position of every recorded entry, in the order
     * they were recorded, for when each phase records a value such as the id of
     * the instance serving it.
     */
    public List<Object> argsAt(int position) {
        return entries.stream().map(entry -> entry.args()[position]).toList();
    }

    /** The names of the methods that ran, in the order they were recorded. */
    public List<String> methodNames() {
        return entries.stream().map(TraceEntry::methodName).toList();
    }

    /** Clears every recorded entry. */
    public void reset() {
        entries.clear();
    }
}
