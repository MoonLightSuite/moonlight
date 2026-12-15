package io.github.moonlightsuite.moonlight.offline.algorithms;

import io.github.moonlightsuite.moonlight.core.space.DefaultDistanceStructure;
import io.github.moonlightsuite.moonlight.core.space.DistanceStructure;
import io.github.moonlightsuite.moonlight.core.space.SpatialModel;
import io.github.moonlightsuite.moonlight.domain.DoubleDomain;
import io.github.moonlightsuite.moonlight.formula.AtomicFormula;
import io.github.moonlightsuite.moonlight.formula.Parameters;
import io.github.moonlightsuite.moonlight.formula.spatial.ReachFormula;
import io.github.moonlightsuite.moonlight.formula.spatial.SomewhereFormula;
import io.github.moonlightsuite.moonlight.offline.monitoring.SpatialTemporalMonitoring;
import io.github.moonlightsuite.moonlight.offline.signal.Signal;
import io.github.moonlightsuite.moonlight.offline.signal.SpatialTemporalSignal;
import io.github.moonlightsuite.moonlight.space.GraphModel;
import io.github.moonlightsuite.moonlight.space.StaticLocationService;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpatialOpTest {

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

    private static GraphModel<Double> chain(int size) {
        GraphModel<Double> g = new GraphModel<>(size);
        for (int i = 0; i + 1 < size; i++) {
            g.add(i, 1.0, i + 1);
            g.add(i + 1, 1.0, i);
        }
        return g;
    }

    /**
     * GitHub issue #36: by STREL definition, somewhere_[0,1] p == true reach_[0,1] p.
     * Two locations linked by an edge of weight 1; p holds only at location 1 and only on [0,1).
     */
    @Test
    void issue36SomewhereEqualsTrueReach() {
        GraphModel<Double> model = chain(2);
        SpatialTemporalSignal<Double> signal = new SpatialTemporalSignal<>(2,
                l -> l == 0 ? step(2, 0, -1) : step(2, 0, 1, 1, -1));

        Map<String, Function<Parameters, Function<Double, Double>>> atoms = new HashMap<>();
        atoms.put("p", par -> v -> v);
        atoms.put("top", par -> v -> Double.POSITIVE_INFINITY);
        Map<String, Function<SpatialModel<Double>, DistanceStructure<Double, ?>>> distances = new HashMap<>();
        distances.put("d", m -> new DefaultDistanceStructure<>(w -> w, new DoubleDomain(), 0.0, 1.0, m));
        var monitoring = new SpatialTemporalMonitoring<Double, Double, Double>(
                new HashMap<>(atoms), new HashMap<>(distances), new DoubleDomain());
        var locSvc = new StaticLocationService<>(model);

        var somewhere = monitoring.monitor(new SomewhereFormula("d", new AtomicFormula("p")))
                .monitor(locSvc, signal);
        var trueReach = monitoring.monitor(new ReachFormula(new AtomicFormula("top"), "d", new AtomicFormula("p")))
                .monitor(locSvc, signal);

        for (int l = 0; l < 2; l++) {
            assertEquals(1.0, trueReach.getSignalAtLocation(l).getValueAt(0.0), "reach at l=" + l);
            assertEquals(1.0, somewhere.getSignalAtLocation(l).getValueAt(0.0), "somewhere at l=" + l + ", t=0");
            assertEquals(-1.0, somewhere.getSignalAtLocation(l).getValueAt(1.5), "somewhere at l=" + l + ", t=1.5");
        }
    }
}
