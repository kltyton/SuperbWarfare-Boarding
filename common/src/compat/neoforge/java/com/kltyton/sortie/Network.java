package com.kltyton.sortie;

import com.kltyton.sortie.hangar.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class Network {
    private record Intent(Action action) implements CustomPacketPayload {
        static final Type<Intent> ID = new Type<>(Platform.id("sortie","intent"));
        public Type<Intent> type(){return ID;}
    }
    private record State(CompoundTag n) implements CustomPacketPayload {
        static final Type<State> ID = new Type<>(Platform.id("sortie","state"));
        public Type<State> type(){return ID;}
    }
    public static void register(IEventBus bus){bus.addListener(Network::registerPackets);}
    private static void registerPackets(RegisterPayloadHandlersEvent e){
        var r=e.registrar("1");
        r.playToServer(Intent.ID, StreamCodec.<RegistryFriendlyByteBuf,Intent>of((b,i)->{
            var a=i.action; b.writeBlockPos(a.center()); b.writeLong(a.version()); b.writeInt(a.op()); b.writeInt(a.a()); b.writeInt(a.b()); b.writeInt(a.c());
        },b->new Intent(new Action(b.readBlockPos(),b.readLong(),b.readInt(),b.readInt(),b.readInt(),b.readInt()))),
                (i,c)->c.enqueueWork(()->Hangar.handle((ServerPlayer)c.player(),i.action)));
        r.playToClient(State.ID, StreamCodec.<RegistryFriendlyByteBuf,State>of((b,s)->b.writeNbt(s.n),b->new State(b.readNbt())),
                (s,c)->c.enqueueWork(()->ClientHooks.receive(s.n)));
    }
    public static void send(Action a){PacketDistributor.sendToServer(new Intent(a));}
    public static void reply(ServerPlayer p,CompoundTag n){PacketDistributor.sendToPlayer(p,new State(n));}
}
