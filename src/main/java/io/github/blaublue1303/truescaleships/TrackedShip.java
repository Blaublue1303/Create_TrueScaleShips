package io.github.blaublue1303.truescaleships;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.map.ShipMapMarker;

/** Everything known about one ship: live pose while it is loaded, otherwise remembered shape + server position. */
public final class TrackedShip {
    /** One picture to draw; world = affine(pixel). */
    public record DrawPart(ShipShape shape, double[] world) {}

    public record View(double x, double z, List<DrawPart> parts) {
        /** The same view drawn k times bigger around the middle of all its parts (k = 1: unchanged). */
        public View enlarged(double k) {
            if (parts.isEmpty() || Math.abs(k - 1) < 1e-9) return this;
            double[] box = null;
            for (DrawPart part : parts) box = Geo.bounds(part.world(), part.shape().width, part.shape().height, box);
            double cx = (box[0] + box[2]) / 2, cz = (box[1] + box[3]) / 2;
            List<DrawPart> big = new ArrayList<>(parts.size());
            for (DrawPart part : parts) big.add(new DrawPart(part.shape(), Geo.scaleAbout(part.world(), cx, cz, k)));
            return new View(x, z, big);
        }
    }

    private record Live(ClientSubLevel main, BlockPos transponder, List<ClientSubLevel> parts) {}

    /** Sable keeps the blocks of ships about 20 million blocks away from spawn. */
    private static final double STORAGE = 1.5e7;

    public final UUID id;
    /** The id as it is written in the config. */
    final String key;
    private final ShapeScanner scanner;
    private ShipMapMarker marker;
    private Live live;
    private Snapshot snapshot;
    private int savedHash;

    private double fromX, fromZ, toX, toZ;
    private double fromYaw, toYaw;
    /** Where the yaw was last derived from; needs a real distance so that hovering ships do not wobble. */
    private double anchorX, anchorZ;
    private boolean yawKnown;
    private long updated;
    private double interval = 500;
    /** Averaged direction (doubled angle) between the ship's own x axis and its direction of travel. */
    private double axisCos, axisSin;
    private final Motion motion = new Motion();
    private final Trail trail = new Trail();
    private Trip trip;

    TrackedShip(ShipMapMarker marker, ShapeScanner scanner) {
        this.id = marker.transponderId();
        this.key = id.toString();
        this.scanner = scanner;
        this.marker = marker;
        fromX = toX = marker.position().x;
        fromZ = toZ = marker.position().z;
        anchorX = toX;
        anchorZ = toZ;
        updated = System.currentTimeMillis();
        Snapshot.load(id, stored -> {
            if (snapshot != null) return;
            snapshot = stored.snapshot();
            savedHash = snapshot.hash();
            if (axisCos == 0 && axisSin == 0) {
                axisCos = stored.axisCos();
                axisSin = stored.axisSin();
            }
            if (!yawKnown) {
                fromYaw = toYaw = stored.yaw();
                yawKnown = true;
            }
        });
    }

    public ShipMapMarker marker() { return marker; }

    public Snapshot snapshot() { return snapshot; }

    /** Blocks per second over the ground, 0 while standing. */
    double speed() { return motion.speed(); }

    /** Map angle of the direction of travel, only meaningful while speed() is not 0. */
    double heading() { return motion.heading(); }

    /** Where the ship is probably going, or null. */
    Trip trip() { return speed() > 0 ? trip : null; }

    Trail trail() { return trail; }

    /** Twice a second: remembers the way and looks for the route the ship is on. */
    void tickTravel(long now, long trailAge) {
        if (!located()) return;
        View place = view(false);
        trail.add(place.x(), place.z(), now, trailAge);
        trip = speed() > 0 ? Trip.find(RouteOverlay.paths(id, marker.dimension()), place.x(), place.z(), heading(), speed()) : null;
    }

    double altitude() {
        return isLive() ? live.main.logicalPose().transformPosition(Vec3.atCenterOf(live.transponder)).y : marker.position().y;
    }

    /** False for a ship that was never seen by this client and is reported inside Sable's ship storage. */
    boolean located() { return isLive() || Math.abs(marker.position().x) < STORAGE && Math.abs(marker.position().z) < STORAGE; }

    /** Blocks over the ground from the player to the ship, or -1 in another dimension. */
    double distanceToPlayer() {
        Player player = Minecraft.getInstance().player;
        if (player == null || !located() || !marker.dimension().equals(player.level().dimension())) return -1;
        View place = view(false);
        return Math.hypot(place.x() - player.getX(), place.z() - player.getZ());
    }

    int averageRgb() { return snapshot == null ? 0x888888 : snapshot.parts().get(0).shape().averageRgb; }

    void updateMarker(ShipMapMarker next) {
        long now = System.currentTimeMillis();
        boolean moved = !next.position().equals(marker.position()) || !next.dimension().equals(marker.dimension());
        boolean sameDimension = next.dimension().equals(marker.dimension());
        marker = next;
        if (!sameDimension) {
            motion.reset();
            trail.clear();
        }
        // The position of an idle ship is only updated now and then, a speed from it would be nonsense.
        if (live == null) {
            if (next.state().equals("IDLE")) motion.reset();
            else motion.sample(next.position().x, next.position().z, now);
        }
        if (!moved && now - updated < interval) return;
        double t = progress(now);
        double x = fromX + (toX - fromX) * t, z = fromZ + (toZ - fromZ) * t;
        double yaw = Geo.lerpAngle(fromYaw, toYaw, t);
        double dx = next.position().x - toX, dz = next.position().z - toZ;
        double distance = Math.hypot(dx, dz);
        interval = Math.clamp(now - updated, 100, 1000);
        updated = now;
        fromX = x;
        fromZ = z;
        toX = next.position().x;
        toZ = next.position().z;
        fromYaw = toYaw = yaw;
        if (!sameDimension || distance > 256) {
            fromX = toX;
            fromZ = toZ;
            anchorX = toX;
            anchorZ = toZ;
        } else if (live != null) {
            anchorX = toX;
            anchorZ = toZ;
        } else if (snapshot != null && Math.hypot(toX - anchorX, toZ - anchorZ) > 1.5) {
            toYaw = Geo.yawForTravel(Math.atan2(toZ - anchorZ, toX - anchorX), axisOffset(), yaw);
            if (!yawKnown) fromYaw = toYaw;
            yawKnown = true;
            anchorX = toX;
            anchorZ = toZ;
        }
    }

    private double progress(long now) { return Math.clamp((now - updated) / interval, 0.0, 1.0); }

    private double axisOffset() {
        if (Math.hypot(axisCos, axisSin) > 1e-4) return Math.atan2(axisSin, axisCos) / 2;
        // Never seen moving: assume that the long side points forward.
        double[] box = snapshot.bounds();
        return box[2] - box[0] >= box[3] - box[1] ? 0 : -Math.PI / 2;
    }

    void setLive(ClientSubLevel main, BlockPos transponder, List<ClientSubLevel> parts) {
        if (live == null) motion.reset();
        live = new Live(main, transponder, parts);
        parts.forEach(scanner::request);
    }

    void clearLive() {
        if (live == null) return;
        live = null;
        motion.reset();
        save();
    }

    boolean isLive() { return live != null && !live.main.isRemoved(); }

    /** Every tick while loaded: follow the real yaw and learn which way the ship normally travels. */
    void tickLive() {
        if (live == null) return;
        if (live.main.isRemoved()) {
            clearLive();
            return;
        }
        Pose3dc pose = live.main.logicalPose();
        fromYaw = toYaw = yaw(pose);
        yawKnown = true;
        double dx = pose.position().x() - live.main.lastPose().position().x();
        double dz = pose.position().z() - live.main.lastPose().position().z();
        double speed = Math.hypot(dx, dz);
        motion.sample(pose.position().x(), pose.position().z(), System.currentTimeMillis());
        if (speed > 0.05 && speed < 20) {
            double doubled = 2 * (toYaw - Math.atan2(dz, dx));
            double weight = Math.min(1, speed) * 0.02;
            axisCos = axisCos * (1 - weight) + Math.cos(doubled) * weight;
            axisSin = axisSin * (1 - weight) + Math.sin(doubled) * weight;
        }
    }

    /** Remembers the current look; called about once per second. */
    void refreshSnapshot() {
        if (!isLive() || !scansComplete()) return;
        Pose3dc pose = live.main.logicalPose();
        Vec3 origin = pose.transformPosition(Vec3.atCenterOf(live.transponder));
        double yaw = yaw(pose);
        List<Snapshot.Part> parts = new ArrayList<>();
        for (ClientSubLevel part : live.parts) {
            ShapeScanner.Scan scan = scanner.get(part);
            if (scan.shape().isEmpty()) continue;
            parts.add(new Snapshot.Part(scan.shape(), Geo.toLocal(affine(part.logicalPose(), scan), origin.x, origin.z, yaw)));
        }
        if (parts.isEmpty()) return;
        snapshot = new Snapshot(List.copyOf(parts));
        if (snapshot.hash() != savedHash) save();
    }

    void save() {
        if (snapshot == null) return;
        savedHash = snapshot.hash();
        Snapshot.save(id, new Snapshot.Stored(snapshot, toYaw, axisCos, axisSin));
    }

    private boolean scansComplete() {
        for (ClientSubLevel part : live.parts) {
            if (part.isRemoved() || scanner.get(part) == null) return false;
        }
        return true;
    }

    /** @param smooth true for per-frame drawing, false for tick based overlays */
    public View view(boolean smooth) {
        if (isLive()) {
            Pose3dc pose = smooth ? live.main.renderPose() : live.main.logicalPose();
            Vec3 origin = pose.transformPosition(Vec3.atCenterOf(live.transponder));
            if (scansComplete()) {
                List<DrawPart> parts = new ArrayList<>();
                for (ClientSubLevel part : live.parts) {
                    ShapeScanner.Scan scan = scanner.get(part);
                    if (!scan.shape().isEmpty()) {
                        parts.add(new DrawPart(scan.shape(), affine(smooth ? part.renderPose() : part.logicalPose(), scan)));
                    }
                }
                if (!parts.isEmpty()) return new View(origin.x, origin.z, parts);
            }
            return remembered(origin.x, origin.z, yaw(pose));
        }
        double t = progress(System.currentTimeMillis());
        return remembered(fromX + (toX - fromX) * t, fromZ + (toZ - fromZ) * t, Geo.lerpAngle(fromYaw, toYaw, t));
    }

    private View remembered(double x, double z, double yaw) {
        if (snapshot == null) return new View(x, z, List.of());
        List<DrawPart> parts = new ArrayList<>(snapshot.parts().size());
        for (Snapshot.Part part : snapshot.parts()) parts.add(new DrawPart(part.shape(), Geo.toWorld(part.local(), x, z, yaw)));
        return new View(x, z, parts);
    }

    private static double yaw(Pose3dc pose) {
        Vec3 axis = pose.transformNormal(new Vec3(1, 0, 0));
        return Math.atan2(axis.z, axis.x);
    }

    /** Pixel -> world, taken from the real 3D pose, so size and rotation always match the ship. */
    private static double[] affine(Pose3dc pose, ShapeScanner.Scan scan) {
        double y = (scan.minY() + scan.maxY() + 1) / 2.0;
        int step = scan.shape().step;
        Vec3 o = pose.transformPosition(new Vec3(scan.minX(), y, scan.minZ()));
        Vec3 u = pose.transformNormal(new Vec3(step, 0, 0));
        Vec3 v = pose.transformNormal(new Vec3(0, 0, step));
        return new double[] {o.x, o.z, u.x, u.z, v.x, v.z};
    }
}
