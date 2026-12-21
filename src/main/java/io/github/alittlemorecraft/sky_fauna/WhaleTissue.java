package io.github.alittlemorecraft.sky_fauna;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

/** Fresh tissue sections from jaw to tail. Each row runs from belly (y=0) to back (y=4). */
final class WhaleTissue {
  enum Material {
    MEAT,
    BLUBBER
  }

  private static final String[][] SECTIONS = {
    {"...........", "..M........", "........M..", "...........", "..........."},
    {"..M........", "...........", "........M..", "...........", "..........."},
    {"..M........", ".M.......M.", "........M..", "........M..", "..........."},
    {"..B........", "..M........", "........B..", "...........", "..........."},
    {"...........", "...........", "...........", "...........", "..........."},
    {"...........", "...........", "...........", "...........", "..........."},
    {"...........", "...........", "...........", "...........", "..........."},
    {"...........", "...........", "...........", "...........", "..........."},
    {".........B.", ".M.......M.", ".........M.", "...........", ".....M....."},
    {".B.......B.", ".M.......M.", "...........", "...........", ".....M....."},
    {"B.........M", "B.........M", ".M.......M.", "...........", ".....MBM..."},
    {".M.......B.", ".MM.....MM.", "...........", "...........", ".....M....."},
    {"B.........M", "M.........M", ".M.......M.", "...........", "....MMMM..."},
    {".M.........", ".M.........", "...........", "...........", ".....M....."},
    {"..........B", "..........B", "...........", "...........", "..........."},
    {".........M.", ".B.......M.", "...........", "...........", "..........."},
    {"..........M", "B.........M", ".M.......M.", "...........", "....MBM...."},
    {".........B.", ".MM......M.", "...........", "...........", ".....M....."},
    {"...........", "M..........", ".M.........", "...........", "....MMM...."},
    {"...........", ".M.......M.", "...........", "...........", "..........."},
    {"...........", ".M.........", "...........", "...........", "..........."},
    {"...........", "...........", ".....MMB...", "......M....", "..........."},
    {"...........", "...........", "...........", "...........", "..........."},
    {"...........", "...BM.MM...", "......M....", "...........", "..........."},
    {"...........", "...MM......", "...........", "...........", "..........."},
    {"...........", "....MM.....", "...........", "...........", "..........."},
  };

  private WhaleTissue() {}

  static Map<BlockPos, Material> create(Set<BlockPos> bones, RandomSource random) {
    var patches = new LinkedHashMap<BlockPos, Material>();
    for (int z = 0; z < SECTIONS.length; z++) {
      for (int y = 0; y < SECTIONS[z].length; y++) {
        String row = SECTIONS[z][y];
        for (int x = 0; x < row.length(); x++) {
          char tissue = row.charAt(x);
          if (tissue != '.') {
            patches.put(
                new BlockPos(x - 5, y, z - 14), tissue == 'M' ? Material.MEAT : Material.BLUBBER);
          }
        }
      }
    }
    // Move a few edge blocks without changing yield or leaving unsupported tissue.
    for (var point : patches.keySet().toArray(BlockPos[]::new)) {
      if (random.nextInt(5) != 0) continue;
      BlockPos choice = point;
      int count = 0;
      for (var next : BlockPos.betweenClosed(point.offset(-1, -1, -1), point.offset(1, 1, 1))) {
        if (point.distManhattan(next) > 2) continue;
        if (bones.contains(next) || patches.containsKey(next)) continue;
        boolean attached = false, adjoining = false;
        for (var neighbour : Direction.values()) {
          var adjacent = next.relative(neighbour);
          attached |= bones.contains(adjacent);
          adjoining |= !point.equals(adjacent) && patches.containsKey(adjacent);
        }
        if (attached && adjoining && random.nextInt(++count) == 0) choice = next.immutable();
      }
      if (!choice.equals(point)) patches.put(choice, patches.remove(point));
    }
    return patches;
  }
}
