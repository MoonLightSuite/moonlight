package io.github.moonlightsuite.moonlight.tests;

import io.github.moonlightsuite.moonlight.core.algorithms.EscapeAlgorithm;
import io.github.moonlightsuite.moonlight.core.base.MoonLightRecord;
import io.github.moonlightsuite.moonlight.core.base.Pair;
import io.github.moonlightsuite.moonlight.core.formula.Formula;
import io.github.moonlightsuite.moonlight.core.formula.Interval;
import io.github.moonlightsuite.moonlight.core.io.DataHandler;
import io.github.moonlightsuite.moonlight.core.space.DefaultDistanceStructure;
import io.github.moonlightsuite.moonlight.core.space.SpatialModel;
import io.github.moonlightsuite.moonlight.domain.BooleanDomain;
import io.github.moonlightsuite.moonlight.domain.DoubleDomain;
import io.github.moonlightsuite.moonlight.formula.AtomicFormula;
import io.github.moonlightsuite.moonlight.formula.temporal.*;
import io.github.moonlightsuite.moonlight.offline.monitoring.TemporalMonitoring;
import io.github.moonlightsuite.moonlight.offline.signal.RecordHandler;
import io.github.moonlightsuite.moonlight.offline.signal.Signal;
import io.github.moonlightsuite.moonlight.offline.signal.mfr.MfrSignal;
import io.github.moonlightsuite.moonlight.space.GraphModel;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.moonlightsuite.moonlight.core.algorithms.SpatialAlgorithms.reach;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests for semantic bugs found by code review.
 * Each test encodes the expected value according to the STL/STREL semantics.
 */
class SemanticBugsTest {

    /**
     * Builds a piecewise-constant signal from (time, value) pairs, ending at {@code end}.
     */
    private static Signal<Double> step(double end, double... timeValuePairs) {
        Signal<Double> s = new Signal<>();
        for (int i = 0; i < timeValuePairs.length; i += 2) {
            s.add(timeValuePairs[i], timeValuePairs[i + 1]);
        }
        s.endAt(end);
        return s;
    }

    private static Signal<Double> monitor1(Formula f, Signal<Double> x) {
        TemporalMonitoring<Double, Double> m = new TemporalMonitoring<>(new DoubleDomain());
        m.addProperty("x", p -> v -> v);
        return m.monitor(f).monitor(x);
    }

    private static Signal<Double> monitor2(Formula f, Signal<double[]> pq) {
        TemporalMonitoring<double[], Double> m = new TemporalMonitoring<>(new DoubleDomain());
        m.addProperty("p", p -> v -> v[0]);
        m.addProperty("q", p -> v -> v[1]);
        return m.monitor(f).monitor(pq);
    }

    private static Signal<double[]> pair(double end, double[] times, double[] p, double[] q) {
        Signal<double[]> s = new Signal<>();
        for (int i = 0; i < times.length; i++) {
            s.add(times[i], new double[]{p[i], q[i]});
        }
        s.endAt(end);
        return s;
    }

    // ------------------------------------------------------------------ temporal

    @Test
    void unboundedOnceAccumulatesOverThePast() {
        // x = 1 on [0,1), 0 on [1,2]  =>  O x = 1 everywhere
        Signal<Double> x = step(2, 0, 1, 1, 0);
        Signal<Double> r = monitor1(new OnceFormula(new AtomicFormula("x")), x);
        assertEquals(1.0, r.getValueAt(1.5), "O x at t=1.5");
    }

    @Test
    void unboundedHistoricallyAccumulatesOverThePast() {
        // x = 0 on [0,1), 1 on [1,2]  =>  H x = 0 everywhere
        Signal<Double> x = step(2, 0, 0, 1, 1);
        Signal<Double> r = monitor1(new HistoricallyFormula(new AtomicFormula("x")), x);
        assertEquals(0.0, r.getValueAt(1.5), "H x at t=1.5");
    }

    @Disabled("Known bug: SlidingWindow uses [u-(b-a), u] instead of [u-b, u-a] for past operators")
    @Test
    void boundedOnceWithPositiveLowerBoundLooksAtTheRightWindow() {
        // x(t) = floor(t) on [0,10];  O_[2,3] x at 5.5 = max x on [2.5, 3.5] = 3
        Signal<Double> x = new Signal<>();
        for (int i = 0; i <= 10; i++) {
            x.add(i, (double) i);
        }
        x.endAt(10);
        Signal<Double> r = monitor1(new OnceFormula(new AtomicFormula("x"), new Interval(2, 3)), x);
        assertEquals(3.0, r.getValueAt(5.5), "O_[2,3] x at t=5.5");
    }

    @Disabled("Known bug: SlidingWindow checks the signal length against b-a instead of b")
    @Test
    void boundedEventuallyOnSignalShorterThanUpperBoundDoesNotThrow() {
        // F_[5,6] x on a signal of length 3: no time point has a defined value.
        Signal<Double> x = step(3, 0, 1, 1, 2, 2, 3);
        Signal<Double> r = assertDoesNotThrow(
                () -> monitor1(new EventuallyFormula(new AtomicFormula("x"), new Interval(5, 6)), x));
        assertTrue(r.isEmpty());
    }

    @Disabled("Known bug: bounded until is computed as (p U q) & F[a,b] q, correct only for a = 0")
    @Test
    void boundedUntilWithPositiveLowerBound() {
        // p > 0 only on [0,1); q > 0 on [0,0.5) and on [4,10].
        // p U_[2,5] q at 0 needs q at some t' in [2,5] with p > 0 on [0,t'): impossible  => -1
        Signal<double[]> s = pair(10,
                new double[]{0, 0.5, 1, 4},
                new double[]{1, 1, -1, -1},
                new double[]{1, -1, -1, 1});
        Signal<Double> r = monitor2(
                new UntilFormula(new AtomicFormula("p"), new AtomicFormula("q"), new Interval(2, 5)), s);
        assertEquals(-1.0, r.getValueAt(0.0), "p U_[2,5] q at t=0");
    }

    @Disabled("Known bug: bounded since is computed as (p S q) & O[a,b] q, correct only for a = 0")
    @Test
    void boundedSinceWithPositiveLowerBound() {
        // q > 0 on [5,6) and [9.5,10]; p < 0 on [7,10].
        // p S_[2,5] q at 10 needs q at t' in [5,8] with p > 0 on (t',10]: impossible  => -1
        Signal<double[]> s = pair(10,
                new double[]{0, 5, 6, 7, 9.5},
                new double[]{1, 1, 1, -1, -1},
                new double[]{-1, 1, -1, -1, 1});
        Signal<Double> r = monitor2(
                new SinceFormula(new AtomicFormula("p"), new AtomicFormula("q"), new Interval(2, 5)), s);
        assertEquals(-1.0, r.getValueAt(10.0), "p S_[2,5] q at t=10");
    }

    @Disabled("Known bug: Segment.addBefore creates a cyclic previous link")
    @Test
    void nestedUnboundedFutureOperators() {
        // x = 3 on [0,1), 1 on [1,2), 2 on [2,3]  =>  G F x = x(3) = 2
        Signal<Double> x = step(3, 0, 3, 1, 1, 2, 2);
        Formula gf = new GloballyFormula(new EventuallyFormula(new AtomicFormula("x")));
        Signal<Double> r = assertDoesNotThrow(() -> monitor1(gf, x));
        assertEquals(2.0, r.getValueAt(0.0), "G F x at t=0");
    }

    // ------------------------------------------------------------------ spatial

    private static GraphModel<Double> chain(int size) {
        GraphModel<Double> g = new GraphModel<>(size);
        for (int i = 0; i + 1 < size; i++) {
            g.add(i, 1.0, i + 1);
            g.add(i + 1, 1.0, i);
        }
        return g;
    }

    @Test
    void quantitativeEscapeTakesTheMinimumAlongTheRoute() {
        // chain 0-1-2, s = [5,5,1], escape_[2,10] at 0: the only target is 2, route 0-1-2 => min = 1
        List<Double> s = List.of(5.0, 5.0, 1.0);
        var ds = new DefaultDistanceStructure<Double, Double>(w -> w, new DoubleDomain(), 2.0, 10.0, chain(3));
        var r = new EscapeAlgorithm<>(ds, new DoubleDomain(), s::get).compute();
        assertEquals(1.0, r.apply(0), "escape_[2,10] at location 0");
    }

    @Test
    void reachWithPositiveLowerBoundFindsLongerPaths() {
        // chain 0-1-2, phi1 everywhere, phi2 only at 2, reach_[2,5] at 0: path 0-1-2 has length 2
        List<Boolean> s1 = List.of(true, true, true);
        List<Boolean> s2 = List.of(false, false, true);
        var ds = new DefaultDistanceStructure<Double, Double>(w -> w, new DoubleDomain(), 2.0, 5.0, chain(3));
        var r = reach(new BooleanDomain(), s1::get, s2::get, ds);
        assertTrue(r.apply(0), "reach_[2,5] at location 0");
    }

    @Test
    void adjacencyMatrixAcceptsNullForMissingEdges() {
        // only 0 -> 1 has a weight: as documented, null means "no edge"
        RecordHandler edges = RecordHandler.createFactory(new Pair<String, DataHandler<?>>("w", DataHandler.REAL));
        double[][][] m = {
                {null, {1.0}, null},
                {null, null, null},
                {null, null, null}
        };
        SpatialModel<MoonLightRecord> model = assertDoesNotThrow(
                () -> SpatialModel.buildSpatialModelFromAdjacencyMatrix(3, edges, m));
        assertNotNull(model.get(0, 1));
        assertNull(model.get(0, 2), "no edge 0 -> 2");
        assertNull(model.get(1, 0), "no edge 1 -> 0");
    }

    @Test
    void mfrSignalIncludesLocationZero() {
        MfrSignal<Double> s = new MfrSignal<>(3, l -> step(1, 0, l));
        assertEquals(0.0, assertDoesNotThrow(() -> s.getValueAt(0, 0.5)), "location 0");
        assertEquals(1.0, s.getValueAt(1, 0.5), "location 1");
        assertEquals(2.0, s.getValueAt(2, 0.5), "location 2");
    }
}
