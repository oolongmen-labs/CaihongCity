package com.caihongcity.projector;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.caihongcity.projector.packet.UpdatePacket;
import com.caihongcity.projector.projector.ProjectorBlock;
import com.caihongcity.projector.projector.ProjectorBlockEntity;
import com.caihongcity.projector.projector.ProjectorContainerMenu;

public final class Slideshow implements ModInitializer {
    public static final String ID = "caihongcity_projector";
    public static final Logger LOGGER = LogManager.getLogger("CaihongCityProjector");

    public static final ResourceLocation UPDATE_CHANNEL = new ResourceLocation(ID, "update");

    public static final ProjectorBlock PROJECTOR = new ProjectorBlock();
    public static final BlockEntityType<ProjectorBlockEntity> PROJECTOR_BLOCK_ENTITY = ProjectorBlockEntity.create();
    public static final BlockItem PROJECTOR_BLOCK_ITEM = new BlockItem(PROJECTOR, new Item.Properties());
    public static final ExtendedScreenHandlerType<ProjectorContainerMenu> PROJECTOR_SCREEN_HANDLER = new ExtendedScreenHandlerType<>(((syncId, inventory, buf) -> new ProjectorContainerMenu(syncId, buf)));

    /**
     * 装了「钢云纪元：生存」时，额外提供一份由铝合金合成的投影仪配方。
     *
     * <p>Fabric 的配方是数据驱动的，而 {@code fabric-resource-loader-v0} 并不支持
     * {@code fabric:load_conditions}，所以不能靠 JSON 里的条件字段实现。
     * 这里改用「按需注册一个内置数据包」：铝合金配方不在 {@code data/} 下（避免无条件加载），
     * 而是放在 {@code resourcepacks/aluminum_compat/} 里，只有检测到钢云生存时才挂上去。
     * 这样配方对客户端来说是正常的服务端同步，创造模式配方书里也能查到，且没装钢云时零副作用。
     */
    private static void registerSteelcloudCompatRecipes() {
        if (!FabricLoader.getInstance().isModLoaded("steelcloud-survival")) {
            LOGGER.info("未检测到 steelcloud-survival，跳过铝合金投影仪配方");
            return;
        }
        FabricLoader.getInstance().getModContainer(ID).ifPresent(container -> {
            boolean registered = ResourceManagerHelper.registerBuiltinResourcePack(
                    new ResourceLocation(ID, "aluminum_compat"), container, ResourcePackActivationType.DEFAULT_ENABLED);
            if (registered) {
                LOGGER.info("已检测到 steelcloud-survival，启用铝合金投影仪配方");
            } else {
                LOGGER.warn("铝合金投影仪配方注册失败（资源包 id 冲突）");
            }
        });
    }

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.BLOCK, new ResourceLocation(ID, "projector"), PROJECTOR);
        Registry.register(BuiltInRegistries.ITEM, new ResourceLocation(ID, "projector"), PROJECTOR_BLOCK_ITEM);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, new ResourceLocation(ID, "projector"), PROJECTOR_BLOCK_ENTITY);
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(content -> content.accept(PROJECTOR_BLOCK_ITEM));
        Registry.register(BuiltInRegistries.MENU, new ResourceLocation(ID, "projector"), PROJECTOR_SCREEN_HANDLER);
        ServerPlayNetworking.registerGlobalReceiver(UPDATE_CHANNEL, ((server, player, handler, buf, responseSender) -> {
            UpdatePacket updatePacket = new UpdatePacket(buf);
            server.execute(() -> updatePacket.handle(player));
        }));
        registerSteelcloudCompatRecipes();
        LOGGER.info("CaihongCity projector initialized");
    }
}
