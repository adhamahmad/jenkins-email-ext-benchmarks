package com.example.benchmarks;
import java.util.*;

/**
 * Minimal stubs that mirror the real Jenkins / email-ext types.
 * No Jenkins runtime is needed — the benchmark only exercises the
 * two algorithmic changes, not the full plugin.
 */
public final class Stubs {

    // ------------------------------------------------------------------ User
    public static class User {
        private final String id;
        public User(String id) { this.id = id; }
        public String getId() { return id; }

        @Override public boolean equals(Object o) {
            return o instanceof User u && u.id.equals(id);
        }
        @Override public int hashCode() { return id.hashCode(); }
    }

    // ------------------------------------------------------------- ChangeLogSet
    public static class Entry {
        private final User author;
        public Entry(User author) { this.author = author; }
        public User getAuthor() { return author; }
    }

    // ------------------------------------------------------- UpstreamCause stub
    /**
     * Represents one node in the upstream-cause tree.
     * Each node optionally holds a "run" and a list of child causes.
     */
    public static class UpstreamCause {
        private final Run upstreamRun;           // null → already-seen / duplicate
        private final List<UpstreamCause> upstreamCauses;

        public UpstreamCause(Run run, List<UpstreamCause> children) {
            this.upstreamRun    = run;
            this.upstreamCauses = children;
        }

        public Run          getUpstreamRun()    { return upstreamRun; }
        public List<UpstreamCause> getUpstreamCauses() { return upstreamCauses; }
    }

    // -------------------------------------------------------------------- Run
    public static class Run {
        private final String id;
        public Run(String id) { this.id = id; }

        @Override public boolean equals(Object o) {
            return o instanceof Run r && r.id.equals(id);
        }
        @Override public int hashCode() { return id.hashCode(); }
    }

    // ---------------------------------------------------------------- Helpers
    /** Build a balanced upstream-cause tree with the given depth and branching. */
    public static UpstreamCause buildCauseTree(int depth, int branching, int[] counter) {
        Run run = new Run("run-" + counter[0]++);
        if (depth == 0) return new UpstreamCause(run, List.of());
        List<UpstreamCause> children = new ArrayList<>();
        for (int i = 0; i < branching; i++) {
            children.add(buildCauseTree(depth - 1, branching, counter));
        }
        return new UpstreamCause(run, children);
    }

    /**
     * Build a cause tree that intentionally contains duplicate Run references
     * so the "skip-if-duplicate" optimisation is exercised.
     */
    public static UpstreamCause buildCauseTreeWithDuplicates(int depth, int branching,
                                                             int[] counter, List<Run> sharedRuns) {
        // every other node reuses a run from the shared pool
        Run run;
        if (!sharedRuns.isEmpty() && counter[0] % 2 == 0) {
            run = sharedRuns.get(counter[0] % sharedRuns.size());
        } else {
            run = new Run("run-" + counter[0]);
            sharedRuns.add(run);
        }
        counter[0]++;

        if (depth == 0) return new UpstreamCause(run, List.of());
        List<UpstreamCause> children = new ArrayList<>();
        for (int i = 0; i < branching; i++) {
            children.add(buildCauseTreeWithDuplicates(depth - 1, branching, counter, sharedRuns));
        }
        return new UpstreamCause(run, children);
    }

    /** Build a flat list of changelog entries with the given number of distinct authors. */
    public static List<Entry> buildChangeSet(int size, int distinctAuthors) {
        List<User> authors = new ArrayList<>();
        for (int i = 0; i < distinctAuthors; i++) authors.add(new User("user-" + i));

        List<Entry> entries = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            entries.add(new Entry(authors.get(i % distinctAuthors)));
        }
        return entries;
    }
}