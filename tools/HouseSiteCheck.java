package cn.crownatlas;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Survey, ownership and operation boundaries. No running game or world. */
public final class HouseSiteCheck {
    private static int checks;
    private static final UUID OWNER = new UUID(5, 21), OTHER = new UUID(5, 22);

    private HouseSiteCheck() {}

    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError(label);
    }

    private static void lot() {
        var lot = SettlementPlan.get(0).plots.stream().filter(p -> p.x() == -20 && p.z() == 47)
                .findFirst().orElseThrow();
        check(lot.use() == SettlementPlan.Use.HOME && lot.face() == Routes.E && lot.floors() == 1
                && lot.a() == 6 && lot.b() == 7, "occupied or moved lot");
        int floor = Atlas.at(lot.doorX(), lot.doorZ()).y();
        check(floor == 82 && HouseSite.door().equals(new BlockPos(lot.doorX() - 1, floor + 1, lot.doorZ())),
                "door is on the wall, not the approach");
        check(HouseSite.sign().equals(new BlockPos(-13, 84, 46)), "doorpost");
        check(HouseSite.plan().key().equals(new HouseDeed.Key("minecraft:overworld", "green/home/southwest")),
                "stable survey key");
        for (var other : SettlementPlan.get(0).plots) {
            if (other == lot) continue;
            int reach = Math.max(other.a(), other.b());
            check(Math.abs(other.x() + 20) > 7 + reach || Math.abs(other.z() - 47) > 6 + reach, "shared lot");
        }
        var shell = new HashSet<BlockPos>();
        check(HouseSite.shell(p -> shell.add(p.immutable())) && shell.size() == 598, "shell count");
        check(!HouseSite.shell(p -> !p.equals(HouseSite.door().above())), "missing top door");
        check(!HouseSite.shell(p -> !p.equals(new BlockPos(-16, 82, 44))), "missing floor");
        check(!HouseSite.shell(p -> !p.equals(new BlockPos(-16, 87, 44))), "missing ceiling");
        check(HouseSite.shell(p -> !p.equals(new BlockPos(-16, 83, 44))), "decoration blocks not structural");
    }

    private static boolean grant(HouseDeed deed, UUID buyer, BlockPos... writes) {
        return HouseInterior.permitted(List.of(writes), cells -> deed.allows(HouseSite.plan().key(), buyer, cells));
    }

    private static void boundary() {
        var plan = HouseSite.plan();
        var carpet = new BlockPos(-16, 83, 46);
        var aisle = carpet.south();
        var house = HouseDeed.vacant(plan);
        check(!grant(house, OWNER, carpet), "editable before sale");
        var ticket = house.offer(OWNER);
        check(!grant(house, OWNER, carpet), "preview granted a right");
        check(house.claim(ticket, OWNER), "claim failed");
        var loaded = HouseDeed.restore(plan, house.snapshot());
        check(!loaded.claim(ticket, OWNER) && !grant(loaded, OTHER, carpet), "old ticket or wrong owner");
        check(!grant(loaded, OWNER), "empty change");
        int inside = 0, editable = 0;
        for (int x = -28; x <= -12; x++) for (int y = 81; y <= 88; y++) for (int z = 40; z <= 54; z++) {
            var at = new BlockPos(x, y, z);
            boolean envelope = x >= -27 && x <= -13 && y >= 82 && y <= 87 && z >= 41 && z <= 53;
            boolean bay = Math.abs(2 * x + 33) <= 3 && y >= 83 && y <= 85
                    && Math.abs(z - 47) >= 1 && Math.abs(z - 47) <= 3;
            if (envelope) inside++;
            if (bay) editable++;
            check(HouseSite.contains(at) == envelope, "envelope "+at);
            check(plan.editable(HouseSite.cell(at)) == bay, "preview "+at);
            check(grant(loaded, OWNER, at) == bay, "build "+at);
            check(grant(loaded, OWNER, carpet, at) == bay && grant(loaded, OWNER, at, carpet) == bay, "mixed "+at);
            check(!grant(loaded, OTHER, at), "stranger "+at);
            if (envelope) check(!LandCharter.protectedAt(at), "overlaps a public site "+at);
        }
        check(inside == 1170 && editable == 72, "unexpected survey area");
        check(grant(loaded, OWNER, carpet, carpet.above()), "two-block furnishing");
        check(!grant(loaded, OWNER, carpet.above(2), carpet.above(3)), "top outside furnishing height");
        check(!grant(loaded, OWNER, carpet, aisle), "bed would cross the aisle");
        check(!grant(loaded, OWNER, carpet, HouseSite.door()), "entry not part of bay");
        check(loaded.snapshot().equals(house.snapshot()), "permissions mutated ownership");
    }

    private static void optionalChair() {
        var id = ResourceLocation.tryParse("another_furniture:oak_chair");
        check(HouseInterior.chair(id, false), "known single chair");
        check(!HouseInterior.chair(id, true), "inventory in chair slot");
        check(!HouseInterior.chair(null, false), "unregistered block");
        for (var other : List.of("minecraft:oak_chair", "other:oak_chair",
                "another_furniture:oak_chair_left", "another_furniture:spruce_chair",
                "another_furniture:seat", "another_furniture:oak_drawer", "another_furniture:service_bell"))
            check(!HouseInterior.chair(ResourceLocation.tryParse(other), false), "unverified furniture " + other);
        var plan = HouseSite.plan();
        var deed = HouseDeed.vacant(plan);
        var bay = new BlockPos(-17, 83, 49);
        check(!grant(deed, OWNER, bay), "chair before purchase");
        check(deed.claim(deed.offer(OWNER), OWNER), "chair deed");
        for (var house : List.of(deed, HouseDeed.restore(plan, deed.snapshot()))) {
            check(grant(house, OWNER, bay) && !grant(house, OTHER, bay), "private chair");
            check(!grant(house, OWNER, new BlockPos(0, 84, 62)), "chair in the road");
            check(!grant(house, OWNER, new BlockPos(-14, 83, 47)), "chair in doorway");
            check(!grant(house, OWNER, bay, bay.north(2)), "second write reaches aisle");
            check(!grant(house, OWNER, bay, HouseSite.CHEST), "second write reaches storage");
        }
    }

    private static void attachments() {
        // A pre-deed doorway with its top one block above the furnishing limit.
        var base = new BlockPos(-18, 84, 44);
        var door = Map.of(base.above(), Direction.DOWN, base.above(2), Direction.DOWN);
        check(HouseSite.plan().editable(HouseSite.cell(base))
                && !HouseSite.plan().editable(HouseSite.cell(base.above(2))), "old doorway fixture");
        check(HouseInterior.removal(List.of(base), p -> true, door::get).isEmpty(), "door top in ceiling gap");
        var low = base.below();
        var fitting = Map.of(base, Direction.DOWN, base.above(), Direction.DOWN);
        check(HouseInterior.removal(List.of(low), p -> true, fitting::get).equals(List.of(low, base, base.above())),
                "door wholly inside");
        var post = new BlockPos(-16, 84, 46);
        var aisle = post.south();
        check(HouseInterior.removal(List.of(post), p -> true, p -> p.equals(aisle) ? Direction.NORTH : null)
                .isEmpty(), "aisle torch attached to post");
        check(HouseInterior.removal(List.of(post), p -> true, p -> p.equals(aisle) ? Direction.SOUTH : null)
                .equals(List.of(post)), "torch on opposite post");
        var rugs = Map.of(base, Direction.DOWN, base.above(), Direction.DOWN, base.above(2), Direction.DOWN);
        check(HouseInterior.removal(List.of(low), p -> true, rugs::get).isEmpty(), "stack crosses top");
        check(HouseInterior.removal(List.of(post), p -> true, p -> p.equals(post.below()) ? Direction.UP : null)
                .equals(List.of(post, post.below())), "hanging lantern");
        check(HouseInterior.removal(List.of(post.below()), p -> true, p -> null).equals(List.of(post.below())),
                "original rug");
        check(HouseInterior.removal(List.of(post), p -> !p.equals(post.west()), p -> {
            check(!p.equals(post.west()), "queried unloaded neighbour");
            return null;
        }).isEmpty(), "unavailable adjacent chunk");
    }

    private static void alterations() {
        var site = new java.util.HashMap<BlockPos, Character>();
        check(HouseSurvey.matches((pos, block) -> HouseSite.contains(pos)
                && site.put(pos.immutable(), block) == null) && site.size() == 1170, "incomplete sale survey");
        var cases = Map.of(HouseSite.CHEST, 'H', HouseSite.CHEST.south(), '.', HouseSite.STOVE, 'T',
                HouseSite.BARREL, 'V', HouseSite.door(), 'N', HouseSite.door().above(), 'N',
                HouseSite.sign(), 'G', new BlockPos(-16, 83, 46), 'M',
                new BlockPos(-17, 84, 45), '.', new BlockPos(-14, 82, 48), 'D');
        for (var entry : cases.entrySet()) {
            var pos = entry.getKey();
            var old = site.get(pos);
            check(old.equals(entry.getValue()), "wrong reference at " + pos);
            site.put(pos, old == '.' ? 'H' : '.');
            check(!HouseSurvey.matches((p, block) -> block.equals(site.get(p))), "still offered at " + pos);
            site.put(pos, old);
            check(HouseSurvey.matches((p, block) -> block.equals(site.get(p))), "repair ignored at " + pos);
        }
    }

    private static void fixtures() {
        var fixed = Set.of(new BlockPos(-20, 83, 42), new BlockPos(-15, 83, 52), new BlockPos(-18, 83, 52));
        int found = 0;
        for (var p : BlockPos.betweenClosed(-28, 81, 40, -12, 88, 54)) {
            check(HouseSite.storage(p) == fixed.contains(p), "wrong container "+p);
            if (!HouseSite.storage(p)) continue;
            found++;
            check(!HouseSite.plan().editable(HouseSite.cell(p)), "inventory removable");
            for (var dir : Direction.values())
                check(!HouseSite.plan().editable(HouseSite.cell(p.relative(dir))), "hopper or chest extension");
        }
        check(found == 3, "missing storage");
        for (boolean owner : List.of(false, true)) for (boolean intact : List.of(false, true)) {
            for (double dist : new double[]{0, Math.nextDown(25d), 25})
                check(HouseStorage.allowed(owner, intact, dist) == (owner && intact), "private access");
            for (double dist : new double[]{Math.nextUp(25d), Double.POSITIVE_INFINITY, Double.NaN, -1})
                check(!HouseStorage.allowed(owner, intact, dist), "invalid reach");
        }
        var outer = HouseSite.door().east();
        var hit = new BlockHitResult(Vec3.atCenterOf(outer), Direction.WEST, outer, false);
        check(!HouseSite.contains(LandCharter.bucketTarget(hit, true, false)), "outside pickup");
        check(HouseSite.contains(LandCharter.bucketTarget(hit, false, false)), "outside pour into house");
        var inn = new BlockPos(-10, 82, 19);
        var road = new BlockPos(0, 82, 40);
        var blocks = new ArrayList<>(List.of(inn, HouseSite.door(), outer, HouseSite.sign(), road, HouseSite.CHEST));
        blocks.removeIf(HouseSite::contains);
        check(blocks.equals(List.of(inn, outer, road)) && !blocks.removeIf(HouseSite::contains), "blast boundary");
        check(LandCharter.protectedAt(inn) && LandCharter.protectedAt(road), "public charter changed");
    }

    public static void main(String[] args) {
        lot();
        alterations();
        boundary();
        fixtures();
        optionalChair();
        attachments();
        System.out.println("HOUSE_SITE_OK checks=" + checks + " envelope=1170 shell=598 editable=72 storage=3 liveForge=false");
    }
}
