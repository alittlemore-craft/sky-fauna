package io.github.alittlemorecraft.sky_fauna;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

final class FaunaFormationTest {
  private FaunaFormationTest() {}

  static void run() {
    if (WhaleSize.fromId("") != WhaleSize.ADULT) throw new AssertionError("Legacy whale");
    for (var size : WhaleSize.values())
      if (WhaleSize.fromId(size.id()) != size) throw new AssertionError("Lost size " + size);
    var family = new WhaleFamily();
    var first = WhaleFamily.flank(Vec3.ZERO, 0, 1);
    var turned = WhaleFamily.flank(Vec3.ZERO, 90, 1);
    family.target(first);
    for (int i = 0; i < 17; i++)
      if (!family.target(turned).equals(first)) throw new AssertionError("Immediate calf turn");
    if (!family.target(turned).equals(turned)) throw new AssertionError("Lost parent turn");
    var forward = new Vec3(0, 0, 1);
    for (int slot = 0; slot <= 4; slot++) {
      var line = FaunaFormation.lane(forward, slot, 0, 15);
      var open = FaunaFormation.lane(forward, slot, 1, 15);
      if (line.x != 0 || line.z != -slot * 15 || (slot > 0 && Math.abs(open.x) < 15))
        throw new AssertionError("No lane transition " + slot);
      var tag = new CompoundTag();
      tag.putUUID("FlightLeader", new UUID(2, 3));
      tag.putInt("FlightSlot", slot);
      var group = new FaunaFormation();
      group.load(tag);
      if (group.wave(160) != 160 + slot * 12) throw new AssertionError("Lost wave delay");
      for (var form : CloudJellyAnatomy.Form.values()) checkWave(group, slot, form);
    }
  }

  private static void checkWave(FaunaFormation group, int slot, CloudJellyAnatomy.Form form) {
    float diameter = slot == 0 ? 4 : 2;
    var open = CloudJellyMotion.sample(form, diameter, 0, 0, 0, true);
    double span = bellWidth(open);
    for (long seed : new long[] {0, 16384, 32768, 49152}) {
      for (int tick = 150; tick < 470; tick++) {
        int age = (tick + 10) % 160 - 10 - slot * 12;
        var stroke =
            new CloudJellyMotion(
                form, diameter, seed, tick, ignored -> 0, false, tick - group.wave(tick));
        if (age <= 0
            && (stroke.bellDepth() > open.bellDepth() + .001 || bellWidth(stroke) < span - .001))
          throw new AssertionError("Early contraction in slot " + slot + " at tick " + tick);
        if (age == 9
            && (Math.abs(stroke.phase() - .225) > .0001
                || stroke.bellDepth() < open.bellDepth() * 1.16
                || bellWidth(stroke) > span * .95))
          throw new AssertionError("Missing full wave stroke in slot " + slot);
        if (age >= 25 && stroke.bellDepth() > open.bellDepth() * 1.10)
          throw new AssertionError("Ordinary stroke masks the wave in slot " + slot);
      }
    }
  }

  private static double bellWidth(CloudJellyMotion frame) {
    double left = 0, right = 0;
    for (int i = 0; i < frame.shape().bell().size(); i++) {
      var box = frame.shell(i);
      left = Math.min(left, box.minX);
      right = Math.max(right, box.maxX);
    }
    return right - left;
  }
}
