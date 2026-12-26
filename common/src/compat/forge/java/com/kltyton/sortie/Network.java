package com.kltyton.sortie;

import com.kltyton.sortie.hangar.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.Optional;

public final class Network {
    private static final SimpleChannel BUS=NetworkRegistry.newSimpleChannel(Platform.id("sortie","hangar"),()->"1","1"::equals,"1"::equals);
    public static void register(IEventBus bus) {
        BUS.registerMessage(0,Action.class,(a,b)->{
            b.writeBlockPos(a.center()); b.writeLong(a.version()); b.writeInt(a.op()); b.writeInt(a.a()); b.writeInt(a.b()); b.writeInt(a.c());
        },b->new Action(b.readBlockPos(),b.readLong(),b.readInt(),b.readInt(),b.readInt(),b.readInt()),(a,ctx)->{
            var c=ctx.get(); c.enqueueWork(()->Hangar.handle(c.getSender(),a)); c.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        BUS.registerMessage(1,CompoundTag.class,(n,b)->b.writeNbt(n),b->b.readNbt(),(n,ctx)->{
            var c=ctx.get(); c.enqueueWork(()->ClientHooks.receive(n)); c.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public static void send(Action a){ BUS.sendToServer(a); }
    public static void reply(ServerPlayer p,CompoundTag n){ BUS.send(PacketDistributor.PLAYER.with(()->p),n); }
}
