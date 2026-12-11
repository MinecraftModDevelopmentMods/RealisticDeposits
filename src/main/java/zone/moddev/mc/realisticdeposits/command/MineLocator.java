package zone.moddev.mc.realisticdeposits.command;

import java.util.*;
import zone.moddev.mc.realisticdeposits.generation.MineWorldData;
import zone.moddev.mc.realisticdeposits.geometry.AbandonedMinePlan;
import zone.moddev.mc.realisticdeposits.geometry.EmeraldDistrict;
import zone.moddev.mc.realisticdeposits.geometry.MinePoint;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;

/** Read-only result selection and a bounded, deterministic regional search. */
public final class MineLocator {
    public static final int DEFAULT_RADIUS = 8192;
    public static final int MAX_RADIUS = 32768;
    public static final List<String> TYPES = Collections.unmodifiableList(Arrays.asList(
            "any", "iron", "coal", "diamond", "gold", "lapis", "emerald", "copper"));
    private MineLocator() { }

    public static String type(DepositDefinition definition) {
        if (definition.isCopper()) return "copper";
        if (definition.isCoal()) return "coal";
        if (definition.isDiamond()) return "diamond";
        if (definition.isGold()) return "gold";
        if (definition.isLapis()) return "lapis";
        if (definition.isEmerald()) return "emerald";
        String resource = definition.resource();
        String name = resource.substring(resource.indexOf(':') + 1);
        return name.endsWith("_ore") ? name.substring(0, name.length() - 4) : name;
    }

    public static boolean matches(String filter, String id, String type) {
        return "any".equals(filter) || filter.equals(id) || filter.equals(type);
    }

    public static String definitionId(String key) {
        int separator = key.indexOf('@');
        String id = separator < 0 ? key : key.substring(0, separator);
        int pipe = id.lastIndexOf("/pipe_");
        return pipe < 0 ? id : id.substring(0, pipe);
    }

    private static String legacyType(String id) {
        for (String type : TYPES) if (!"any".equals(type) && id.contains("_" + type + "_")) return type;
        return id;
    }

    public static Location recorded(MineWorldData data, String filter, int x, int z, int radius) {
        if (data == null) return null;
        Location best = null;
        for (Map.Entry<String, AbandonedMinePlan> entry : data.plans().entrySet()) {
            DepositDefinition definition = data.definition(entry.getKey());
            String id = definition == null ? definitionId(entry.getKey()) : definition.id();
            String type = definition == null ? legacyType(id) : type(definition);
            if (!matches(filter, id, type)) continue;
            AbandonedMinePlan plan = entry.getValue();
            MinePoint entrance = plan.entrance();
            boolean built = !data.unbuiltMinesInChunk(Math.floorDiv(entrance.x(), 16),
                    Math.floorDiv(entrance.z(), 16)).contains(entry.getKey());
            Location result = new Location(id, type, entry.getKey(), plan.landing(), entrance, built);
            if (squared(entrance, x, z) <= (double) radius * radius && better(result, best, x, z, true)) best = result;
        }
        return best;
    }

    public static double squared(MinePoint p, int x, int z) {
        double dx = (double) p.x() - x, dz = (double) p.z() - z;
        return dx * dx + dz * dz;
    }

    public static boolean better(Location a, Location b, int x, int z, boolean entrance) {
        if (b == null) return true;
        MinePoint pa = entrance ? a.entrance : a.target, pb = entrance ? b.entrance : b.target;
        int distance = Double.compare(squared(pa, x, z), squared(pb, x, z));
        return distance < 0 || (distance == 0 && a.key.compareTo(b.key) < 0);
    }

    public static final class Location {
        public final String id, type, key;
        public final MinePoint target, entrance;
        public final boolean entranceBuilt;
        public Location(String id, String type, String key, MinePoint target, MinePoint entrance, boolean built) {
            this.id = id; this.type = type; this.key = key;
            this.target = target; this.entrance = entrance; this.entranceBuilt = built;
        }
    }

    public static final class Cell {
        public final DepositDefinition definition;
        public final int x, z, candidateIndex;
        public final double minimumSquared;
        Cell(DepositDefinition definition, int x, int z, double distance) {
            this(definition,x,z,distance,0);
        }
        Cell(DepositDefinition definition, int x, int z, double distance,int candidateIndex) {
            this.definition = definition; this.x = x; this.z = z; minimumSquared = distance;
            this.candidateIndex=candidateIndex;
        }
    }

    /** Spatial lower bounds include every supported planner's possible centre offset. */
    public static final class Search {
        private final PriorityQueue<Cell> cells = new PriorityQueue<>(Comparator
                .comparingDouble((Cell c) -> c.minimumSquared).thenComparing(c -> c.definition.id())
                .thenComparingInt(c -> c.x).thenComparingInt(c -> c.z).thenComparingInt(c -> c.candidateIndex));
        private final int x, z, radius;
        private Location best;
        private int visited;
        public Search(List<DepositDefinition> definitions, int x, int z, int radius) {
            if (radius < 1 || radius > MAX_RADIUS) throw new IllegalArgumentException("Radius must be 1.." + MAX_RADIUS);
            this.x = x; this.z = z; this.radius = radius;
            for (DepositDefinition definition : definitions) {
                int size = Math.multiplyExact(definition.regionSpacingChunks(), 16);
                int padding = definition.isDiamondPipe() ? definition.pipe().districtRadius()
                        + definition.pipe().upperDiameter().maximum() + 2
                        : definition.isLapis() ? 32 : definition.isEmerald() ? EmeraldDistrict.searchRadius(definition) : 0;
                long reach = (long) radius + padding;
                int minX = (int) Math.floorDiv((long) x - reach, size), maxX = (int) Math.floorDiv((long) x + reach, size);
                int minZ = (int) Math.floorDiv((long) z - reach, size), maxZ = (int) Math.floorDiv((long) z + reach, size);
                if ((long) (maxX - minX + 1) * (maxZ - minZ + 1) + cells.size() > 65536)
                    throw new IllegalArgumentException("Search covers too many regions; reduce the radius or select one deposit type");
                for (int rx = minX; rx <= maxX; rx++) for (int rz = minZ; rz <= maxZ; rz++) {
                    long left = (long) rx * size - padding, right = (long) (rx + 1) * size - 1 + padding;
                    long near = (long) rz * size - padding, far = (long) (rz + 1) * size - 1 + padding;
                    if (right < -29999984 || left > 29999984 || far < -29999984 || near > 29999984) continue;
                    double dx = Math.max(0, Math.max(left - x, x - right));
                    double dz = Math.max(0, Math.max(near - z, z - far));
                    double distance = dx * dx + dz * dz;
                    if (distance <= (double) radius * radius) cells.add(new Cell(definition, rx, rz, distance));
                }
            }
        }
        public Cell next() {
            if (cells.isEmpty() || (best != null && cells.peek().minimumSquared > squared(best.target, x, z))) return null;
            visited++;Cell cell=cells.remove();
            // Enqueue one copper site at a time: dense regions must not multiply queue memory.
            if(cell.definition.isCopper()&&cell.candidateIndex+1<cell.definition.copper().candidateSites())
                cells.add(new Cell(cell.definition,cell.x,cell.z,cell.minimumSquared,cell.candidateIndex+1));
            return cell;
        }
        public void consider(Location value) {
            if (squared(value.target, x, z) <= (double) radius * radius && better(value, best, x, z, false)) best = value;
        }
        public Location best() { return best; }
        public int visited() { return visited; }
    }
}
