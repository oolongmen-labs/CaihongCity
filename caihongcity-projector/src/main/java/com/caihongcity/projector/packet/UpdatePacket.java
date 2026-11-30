package com.caihongcity.projector.packet;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.caihongcity.projector.Slideshow;
import com.caihongcity.projector.SlideshowClient;
import com.caihongcity.projector.util.SlideLocation;
import com.caihongcity.projector.projector.ProjectorBlock;
import com.caihongcity.projector.projector.ProjectorBlockEntity;

public class UpdatePacket {
    /** 允许编辑投影仪的最大距离（格）。 */
    private static final int MAX_EDIT_DISTANCE = 32;

    private final BlockPos blockPos;
    private final ProjectorBlockEntity.ProjectorBlockEntityData data;
    private final ProjectorBlock.InternalRotation rotation;

    public UpdatePacket(BlockPos blockPos, ProjectorBlockEntity.ProjectorBlockEntityData data, ProjectorBlock.InternalRotation rotation) {
        this.blockPos = blockPos;
        this.data = data;
        this.rotation = rotation;
    }

    public UpdatePacket(FriendlyByteBuf buf) {
        this.data = new ProjectorBlockEntity.ProjectorBlockEntityData();
        this.blockPos = buf.readBlockPos();
        this.data.setLocation(buf.readUtf());
        this.data.setColor(buf.readInt());
        this.data.setWidth(buf.readFloat());
        this.data.setHeight(buf.readFloat());
        this.data.setOffsetX(buf.readFloat());
        this.data.setOffsetY(buf.readFloat());
        this.data.setOffsetZ(buf.readFloat());
        this.data.setDoubleSided(buf.readBoolean());
        this.data.setKeepAspectRatio(buf.readBoolean());
        this.rotation = Enum.valueOf(ProjectorBlock.InternalRotation.class, buf.readUtf());
    }

    public FriendlyByteBuf writeToBuf() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeBlockPos(this.blockPos);
        buf.writeUtf(this.data.getLocation());
        buf.writeInt(this.data.getColor());
        buf.writeFloat(this.data.getWidth());
        buf.writeFloat(this.data.getHeight());
        buf.writeFloat(this.data.getOffsetX());
        buf.writeFloat(this.data.getOffsetY());
        buf.writeFloat(this.data.getOffsetZ());
        buf.writeBoolean(this.data.isDoubleSided());
        buf.writeBoolean(this.data.isKeepAspectRatio());
        buf.writeUtf(this.rotation.name());
        return buf;
    }

    public void sendToServer() {
        ClientPlayNetworking.send(SlideshowClient.UPDATE_CHANNEL, this.writeToBuf());
    }

    public void handle(ServerPlayer player) {
        // 安全校验（原版缺失）：内容必须是 http/https 链接或合法的 pack: 位置，且写入者得在方块附近。
        // 否则任何客户端都能对任意坐标的投影仪写入任意内容，进整合包后就是「任意客户端被指挥去拉任意地址」。
        if (!SlideLocation.isAcceptable(this.data.getLocation())) {
            Slideshow.LOGGER.warn("Rejected slide location from player {}: unsupported location", player.getGameProfile().getName());
            return;
        }
        if (player.blockPosition().distSqr(this.blockPos) > MAX_EDIT_DISTANCE * MAX_EDIT_DISTANCE) {
            Slideshow.LOGGER.warn("Rejected slide update from player {}: too far from {}", player.getGameProfile().getName(), this.blockPos);
            return;
        }
        Level level = player.getCommandSenderWorld();
        if (level.isLoaded(this.blockPos)) {
            BlockEntity blockEntity = level.getBlockEntity(this.blockPos);
            if (blockEntity instanceof ProjectorBlockEntity projectorBlockEntity) {
                projectorBlockEntity.setProjectorBlockEntityData(this.data, this.rotation);
            }
        }
    }
}