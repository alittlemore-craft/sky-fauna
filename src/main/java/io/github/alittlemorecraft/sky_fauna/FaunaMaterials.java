package io.github.alittlemorecraft.sky_fauna;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.HoneycombItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FaunaMaterials {
  private static final DeferredRegister.Blocks BLOCKS =
      DeferredRegister.createBlocks(SkyFaunaMod.ID);
  private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SkyFaunaMod.ID);
  private static final DeferredRegister<CreativeModeTab> TABS =
      DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SkyFaunaMod.ID);

  public static final DeferredBlock<Block> WHALE_BONE_BLOCK =
      BLOCKS.registerSimpleBlock("whale_bone_block", boneProperties(2.0F));
  public static final DeferredBlock<Block> CRACKED_WHALE_BONE_BLOCK =
      BLOCKS.registerSimpleBlock("cracked_whale_bone_block", boneProperties(1.5F));
  public static final DeferredBlock<Block> WHALE_MEAT_BLOCK =
      BLOCKS.registerSimpleBlock(
          "whale_meat_block",
          BlockBehaviour.Properties.of()
              .mapColor(MapColor.COLOR_PINK)
              .strength(1.0F)
              .sound(SoundType.SLIME_BLOCK));
  public static final DeferredBlock<Block> WHALE_BLUBBER_BLOCK =
      BLOCKS.registerSimpleBlock(
          "whale_blubber_block",
          BlockBehaviour.Properties.of()
              .mapColor(MapColor.TERRACOTTA_YELLOW)
              .strength(0.7F)
              .sound(SoundType.HONEY_BLOCK));
  public static final DeferredBlock<Block> JELLY_LIGHT =
      BLOCKS.registerSimpleBlock(
          "jelly_light",
          BlockBehaviour.Properties.of()
              .mapColor(MapColor.COLOR_LIGHT_BLUE)
              .strength(0.3F)
              .sound(SoundType.GLASS)
              .lightLevel(state -> 12));

  static {
    blockItem(WHALE_BONE_BLOCK);
    blockItem(CRACKED_WHALE_BONE_BLOCK);
    blockItem(WHALE_MEAT_BLOCK);
    blockItem(WHALE_BLUBBER_BLOCK);
  }

  private static final DeferredItem<BlockItem> JELLY_LIGHT_ITEM = blockItem(JELLY_LIGHT);

  public static final DeferredItem<Item> RAW_WHALE_MEAT =
      describedItem(
          "raw_whale_meat",
          new Item.Properties()
              .food(new FoodProperties.Builder().nutrition(6).saturationModifier(0.8F).build()));
  public static final DeferredItem<Item> COOKED_WHALE_MEAT =
      describedItem(
          "cooked_whale_meat",
          new Item.Properties()
              .food(
                  new FoodProperties.Builder()
                      .nutrition(10)
                      .saturationModifier(1.2F)
                      .effect(() -> new MobEffectInstance(MobEffects.SLOW_FALLING, 100), 1.0F)
                      .build()));
  public static final DeferredItem<Item> WHALE_BONE_DUST =
      describedItem("whale_bone_dust", new Item.Properties());
  public static final DeferredItem<Item> WHALE_BLUBBER =
      ITEMS.register("whale_blubber", () -> new BlubberItem(new Item.Properties()));
  public static final DeferredItem<Item> WHALE_STEW =
      describedItem(
          "whale_stew",
          new Item.Properties()
              .stacksTo(1)
              .food(
                  new FoodProperties.Builder()
                      .nutrition(12)
                      .saturationModifier(1.2F)
                      .usingConvertsTo(Items.BOWL)
                      .build()));
  public static final DeferredItem<Item> LUMINOUS_JELLY_GEL =
      describedItem("luminous_jelly_gel", new Item.Properties());
  public static final DeferredItem<Item> RAW_RAY_FILLET =
      describedItem("raw_ray_fillet", new Item.Properties().food(Foods.COD));
  public static final DeferredItem<Item> COOKED_RAY_FILLET =
      describedItem("cooked_ray_fillet", new Item.Properties().food(Foods.COOKED_COD));

  static {
    TABS.register(
        "materials",
        () ->
            CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.sky_fauna.materials"))
                .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
                .icon(() -> JELLY_LIGHT_ITEM.get().getDefaultInstance())
                .displayItems(
                    (parameters, output) ->
                        ITEMS.getEntries().forEach(holder -> output.accept(holder.get())))
                .build());
  }

  private FaunaMaterials() {}

  public static void register(IEventBus modBus) {
    BLOCKS.register(modBus);
    ITEMS.register(modBus);
    TABS.register(modBus);
  }

  private static BlockBehaviour.Properties boneProperties(float hardness) {
    return BlockBehaviour.Properties.of()
        .mapColor(MapColor.SAND)
        .strength(hardness)
        .sound(SoundType.BONE_BLOCK)
        .requiresCorrectToolForDrops();
  }

  private static DeferredItem<BlockItem> blockItem(DeferredBlock<Block> block) {
    return ITEMS.register(
        block.getId().getPath(), () -> new DescribedBlockItem(block.get(), new Item.Properties()));
  }

  private static DeferredItem<Item> describedItem(String name, Item.Properties properties) {
    return ITEMS.register(name, () -> new DescribedItem(properties));
  }

  private static Component tooltip(String descriptionId) {
    return Component.translatable(descriptionId + ".tooltip").withStyle(ChatFormatting.GRAY);
  }

  private static class DescribedItem extends Item {
    DescribedItem(Properties properties) {
      super(properties);
    }

    @Override
    public void appendHoverText(
        ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
      lines.add(tooltip(getDescriptionId()));
    }
  }

  private static final class DescribedBlockItem extends BlockItem {
    DescribedBlockItem(Block block, Properties properties) {
      super(block, properties);
    }

    @Override
    public void appendHoverText(
        ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
      lines.add(tooltip(getDescriptionId()));
    }
  }

  private static final class BlubberItem extends DescribedItem {
    BlubberItem(Properties properties) {
      super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
      var level = context.getLevel();
      BlockPos position = context.getClickedPos();
      var state = level.getBlockState(position);
      var blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
      if (!(state.getBlock() instanceof WeatheringCopper)
          || !ResourceLocation.DEFAULT_NAMESPACE.equals(blockId.getNamespace())) {
        return InteractionResult.PASS;
      }

      var waxedId = ResourceLocation.withDefaultNamespace("waxed_" + blockId.getPath());
      var waxed =
          HoneycombItem.getWaxed(state)
              .filter(result -> waxedId.equals(BuiltInRegistries.BLOCK.getKey(result.getBlock())));
      if (waxed.isEmpty() || !level.setBlock(position, waxed.get(), Block.UPDATE_ALL_IMMEDIATE)) {
        return InteractionResult.PASS;
      }

      var player = context.getPlayer();
      var stack = context.getItemInHand();
      if (player instanceof ServerPlayer serverPlayer) {
        CriteriaTriggers.ITEM_USED_ON_BLOCK.trigger(serverPlayer, position, stack);
      }

      stack.consume(1, player);
      level.gameEvent(GameEvent.BLOCK_CHANGE, position, GameEvent.Context.of(player, waxed.get()));
      level.levelEvent(player, 3003, position, 0);
      return InteractionResult.sidedSuccess(level.isClientSide);
    }
  }
}
