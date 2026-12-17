package com.cameratest.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A real UVC frame interval, expressed in 100 ns units. */
public final class FrameInterval {
    public enum Kind {
        DISCRETE,
        CONTINUOUS
    }

    private final Kind kind;
    private final int selected100ns;
    private final Integer default100ns;
    private final Integer min100ns;
    private final Integer max100ns;
    private final Integer step100ns;
    private final List<Integer> supported100ns;
    private final long fpsMilli;

    public static FrameInterval discrete(int selected100ns, List<Integer> supported100ns) {
        return new FrameInterval(Kind.DISCRETE, selected100ns, selected100ns, null, null,
                null, supported100ns);
    }

    public static FrameInterval discrete(int selected100ns, Integer default100ns,
                                         List<Integer> supported100ns) {
        return new FrameInterval(Kind.DISCRETE, selected100ns, default100ns, null, null,
                null, supported100ns);
    }

    public static FrameInterval continuous(int selected100ns, Integer default100ns,
                                           int min100ns, int max100ns, Integer step100ns) {
        return new FrameInterval(Kind.CONTINUOUS, selected100ns, default100ns, min100ns,
                max100ns, step100ns, Collections.<Integer>emptyList());
    }

    private FrameInterval(Kind kind, int selected100ns, Integer default100ns,
                          Integer min100ns, Integer max100ns, Integer step100ns,
                          List<Integer> supported100ns) {
        this.kind = Objects.requireNonNull(kind, "kind");
        if (selected100ns <= 0) {
            throw new IllegalArgumentException("selected100ns must be positive");
        }
        this.selected100ns = selected100ns;
        if (default100ns != null && default100ns <= 0) {
            throw new IllegalArgumentException("default100ns must be positive");
        }
        this.default100ns = default100ns;
        if (kind == Kind.DISCRETE) {
            Objects.requireNonNull(supported100ns, "supported100ns");
            if (supported100ns.isEmpty()) {
                throw new IllegalArgumentException("discrete intervals cannot be empty");
            }
            List<Integer> copy = new ArrayList<Integer>(supported100ns.size());
            for (Integer interval : supported100ns) {
                if (interval == null || interval <= 0) {
                    throw new IllegalArgumentException("supported intervals must be positive");
                }
                copy.add(interval);
            }
            if (!copy.contains(selected100ns)) {
                throw new IllegalArgumentException("selected interval must be declared");
            }
            if (default100ns != null && !copy.contains(default100ns)) {
                throw new IllegalArgumentException("default interval must be declared");
            }
            this.supported100ns = Collections.unmodifiableList(copy);
            this.min100ns = null;
            this.max100ns = null;
            this.step100ns = null;
        } else {
            if (min100ns == null || max100ns == null || min100ns <= 0 || max100ns < min100ns) {
                throw new IllegalArgumentException("invalid continuous interval range");
            }
            if (selected100ns < min100ns || selected100ns > max100ns) {
                throw new IllegalArgumentException("selected interval outside declared range");
            }
            if (default100ns != null
                    && (default100ns < min100ns || default100ns > max100ns)) {
                throw new IllegalArgumentException("default interval outside declared range");
            }
            if (step100ns != null && step100ns < 0) {
                throw new IllegalArgumentException("step100ns cannot be negative");
            }
            this.min100ns = min100ns;
            this.max100ns = max100ns;
            this.step100ns = step100ns;
            this.supported100ns = Collections.emptyList();
        }
        this.fpsMilli = Math.round(10_000_000_000d / selected100ns);
    }

    public Kind getKind() {
        return kind;
    }

    public int getSelected100ns() {
        return selected100ns;
    }

    public Integer getDefault100ns() {
        return default100ns;
    }

    public Integer getMin100ns() {
        return min100ns;
    }

    public Integer getMax100ns() {
        return max100ns;
    }

    public Integer getStep100ns() {
        return step100ns;
    }

    public List<Integer> getSupported100ns() {
        return supported100ns;
    }

    public long getFpsMilli() {
        return fpsMilli;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof FrameInterval)) {
            return false;
        }
        FrameInterval that = (FrameInterval) other;
        return selected100ns == that.selected100ns && kind == that.kind
                && Objects.equals(default100ns, that.default100ns)
                && Objects.equals(min100ns, that.min100ns)
                && Objects.equals(max100ns, that.max100ns)
                && Objects.equals(step100ns, that.step100ns)
                && supported100ns.equals(that.supported100ns);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, selected100ns, default100ns, min100ns, max100ns,
                step100ns, supported100ns);
    }

    @Override
    public String toString() {
        return "FrameInterval{" + kind + ", selected100ns=" + selected100ns
                + ", fpsMilli=" + fpsMilli + '}';
    }
}
