package com.example.benchmarks;

import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;
import com.example.benchmarks.Stubs.*;

import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Benchmarks for the two algorithmic changes in
 * UpstreamComitterSinceLastSuccessRecipientProvider.
 *
 * Optimization 1 – collectUpstreamBuilds
 * OLD: result.add(r) always, then recurse unconditionally
 * NEW: result.add(r) is used as the guard — skip subtree when already seen
 *
 * Optimization 2 – addUpstreamCommittersTriggeringBuild
 * OLD: addUsers(singleton(user), ...) called once per change entry
 * NEW: batch all authors into a Set, then call addUsers once
 *
 * Run:
 * mvn clean package -q
 * java -jar target/benchmarks.jar
 *
 * Quick smoke-test (faster, less accurate):
 * java -jar target/benchmarks.jar -wi 1 -i 2 -f 1
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
@State(Scope.Thread)
public class UpstreamCommitterBenchmark {

    // ------------------------------------------------------------------ params

    /** Tree depth for the upstream-cause graph. */
    @Param({"5" })
    int treeDepth;

    /** Branching factor per node. */
    @Param({ "4" })
    int treeBranching;

    /** Number of changelog entries per upstream build. */
    @Param({ "100" })
    int changeSetSize;

    /** How many distinct authors appear across the changelog entries. */
    @Param({ "20" })
    int distinctAuthors;

    // ------------------------------------------------------------------ state

    UpstreamCause causeTreeWithDuplicates;
    List<Entry> changeSet;

    @Setup(Level.Trial)
    public void setup() {
        causeTreeWithDuplicates = Stubs.buildCauseTreeWithDuplicates(
                treeDepth, treeBranching, new int[] { 0 }, new ArrayList<>());
        changeSet = Stubs.buildChangeSet(changeSetSize, distinctAuthors);
    }

    // ====================================================================
    // Optimization 1 — collectUpstreamBuilds
    // ====================================================================

    /**
     * OLD: always calls result.add(r) and always recurses into children,
     * even when r was already in the set.
     */

    @Benchmark
    public Set<Run> opt1_old_withDuplicates(Blackhole bh) {
        Set<Run> result = new HashSet<>();
        collectOld(causeTreeWithDuplicates, result);
        return result;
    }

    @Benchmark
    public Set<Run> opt1_new_withDuplicates(Blackhole bh) {
        Set<Run> result = new HashSet<>();
        collectNew(causeTreeWithDuplicates, result);
        return result;
    }

    // ====================================================================
    // Optimization 2 — addUsers call pattern
    // ====================================================================

    /**
     * OLD: addUsers(singleton(user), ...) is called once per changelog entry.
     * Simulated by collecting results into a list — one list per call.
     */
    @Benchmark
    public List<User> opt2_old() {
        List<User> collected = new ArrayList<>();
        for (Entry change : changeSet) {
            addUsers(Collections.singleton(change.getAuthor()), collected); // one call per entry
        }
        return collected;
    }

    /**
     * NEW: gather all authors into a Set first, then call addUsers once.
     */
    @Benchmark
    public List<User> opt2_new() {
        Set<User> users = new HashSet<>();
        for (Entry change : changeSet) {
            users.add(change.getAuthor());
        }
        List<User> collected = new ArrayList<>();
        addUsers(users, collected); // one call total
        return collected;
    }

    // ====================================================================
    // Combined — both optimizations together (realistic end-to-end path)
    // ====================================================================

    @Benchmark
    public Object combined_old() {
        Set<Run> runs = new HashSet<>();
        List<User> collected = new ArrayList<>();
        collectOld(causeTreeWithDuplicates, runs);
        for (Entry change : changeSet) {
            addUsers(Collections.singleton(change.getAuthor()), collected);
        }
        return collected;
    }

    @Benchmark
    public Object combined_new() {
        Set<Run> runs = new HashSet<>();
        List<User> collected = new ArrayList<>();
        collectNew(causeTreeWithDuplicates, runs);
        Set<User> users = new HashSet<>();
        for (Entry change : changeSet) {
            users.add(change.getAuthor());
        }
        addUsers(users, collected);
        return collected;
    }

    // ====================================================================
    // Algorithm implementations
    // ====================================================================

    /** OLD collectUpstreamBuilds — no duplicate guard on recursion */
    private static void collectOld(UpstreamCause cause, Set<Run> result) {
        Run r = cause.getUpstreamRun();
        if (r != null) {
            result.add(r); // always add (may be no-op)
            for (UpstreamCause c : cause.getUpstreamCauses()) {
                collectOld(c, result); // always recurse
            }
        }
    }

    /** NEW collectUpstreamBuilds — result.add() return value guards recursion */
    private static void collectNew(UpstreamCause cause, Set<Run> result) {
        Run r = cause.getUpstreamRun();
        if (r != null && result.add(r)) { // skip subtree if duplicate
            for (UpstreamCause c : cause.getUpstreamCauses()) {
                collectNew(c, result);
            }
        }
    }

    private static void addUsers(Set<User> users, List<User> out) {
        for (User u : users) {
            if (!out.contains(u))
                out.add(u);
        }
    }

    // ====================================================================
    // main — run directly from IDE if desired
    // ====================================================================
    public static void main(String[] args) throws Exception {
        Options opt = new OptionsBuilder()
                .include(UpstreamCommitterBenchmark.class.getSimpleName())
                .warmupIterations(2)
                .measurementIterations(3)
                .forks(1)
                .build();
        new Runner(opt).run();
    }
}
