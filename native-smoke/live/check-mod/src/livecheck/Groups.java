package livecheck;

import java.util.ArrayList;
import java.util.List;

public final class Groups {
    private Groups() {
    }

    // Comma-separated groups run one after the other in one game (or sharded across --shards N).
    // The runner script reads the switch case labels below to validate group names and expand "all".
    public static List<Step> get(String group) {
        List<Step> all = new ArrayList<>();
        for (String one : group.split(",")) {
            switch (one) {
                case "shell":
                    all.addAll(ShellAndQuickBarTests.steps());
                    break;
                case "player":
                    all.addAll(PlayerTabTests.steps());
                    break;
                case "officers":
                    all.addAll(OfficersTabTests.steps());
                    break;
                case "fleet":
                    all.addAll(FleetTabTests.steps());
                    break;
                case "cargo":
                    all.addAll(CargoTabTests.steps());
                    break;
                case "colonies":
                    all.addAll(ColoniesTabTests.steps());
                    break;
                case "factions":
                    all.addAll(FactionsTabTests.steps());
                    break;
                case "sector":
                    all.addAll(SectorTabTests.steps());
                    break;
                case "world":
                    all.addAll(WorldTabTests.steps());
                    break;
                default:
                    throw new IllegalArgumentException("Unknown group " + one);
            }
        }
        return all;
    }
}
