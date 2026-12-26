package com.kltyton.sortie.voice;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatClientApi;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MergeClientSoundEvent;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Runs against the packaged plugin with local API events. No sound device or server. */
public final class RadioChecks {
    private final Map<Class<?>, Consumer<Object>> handlers = new HashMap<>();
    private boolean muted, disabled, disconnected, group;
    private int merged;
    private short[] filtered;
    private final UUID speaker = UUID.randomUUID();
    private final VoicechatClientApi api = event(VoicechatClientApi.class, (self, method, args) ->
        switch (method.getName()) {
            case "isMuted" -> muted;
            case "isDisabled" -> disabled;
            case "isDisconnected" -> disconnected;
            case "getGroup" -> group ? event(Group.class, (o, m, a) -> null) : null;
            default -> throw new AssertionError(method);
        });

    private static <T> T event(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private void send() {
        handlers.get(MergeClientSoundEvent.class).accept(event(MergeClientSoundEvent.class, (self, method, args) -> {
            if (method.getName().equals("getVoicechat")) return api;
            if (!method.getName().equals("mergeAudio")) throw new AssertionError(method);
            short[] frame = (short[]) args[0];
            check(frame.length == 960 && frame[0] == 750 && frame[959] == 750, "20 ms mono downmix");
            merged++;
            return null;
        }));
    }

    private void receive(float distance) {
        filtered = null;
        Signals.players = Map.of(speaker, distance);
        short[] input = new short[960];
        Arrays.fill(input, (short) 3000);
        var type = ClientReceiveSoundEvent.EntitySound.class;
        handlers.get(type).accept(event(type, (self, method, args) -> switch (method.getName()) {
            case "getVoicechat" -> api;
            case "getId" -> speaker;
            case "getDistance" -> 32f;
            case "getRawAudio" -> input;
            case "setRawAudio" -> { filtered = (short[]) args[0]; yield null; }
            default -> throw new AssertionError(method);
        }));
    }

    @SuppressWarnings("unchecked")
    private void verify(boolean radio) {
        new RadioPlugin().registerEvents(event(EventRegistration.class, (self, method, args) -> {
            handlers.put((Class<?>) args[0], (Consumer<Object>) args[1]);
            return null;
        }));
        check(handlers.size() == 3, "listener registration");
        RadioFeed.share(true);
        check(!RadioFeed.sharing(), "offline sharing");
        RadioFeed feed = RadioFeed.create(1);
        ByteBuffer stereo = ByteBuffer.allocate(44100 * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 44100; i++) stereo.putShort((short) 1000).putShort((short) 2000);
        feed.append(stereo.flip(), 2, 44100, false);
        send();
        check(merged == 0 && stereo.position() == 0, "implicit sharing or consumed source buffer");
        for (int mode = 0; mode < 4; mode++) {
            send();
            check(!RadioFeed.sharing() && merged == mode, "unexpected automatic restart");
            RadioFeed.share(true);
            send();
            check(merged == mode + 1, "opt-in feed missing");
            muted = mode == 0;
            disconnected = mode == 1;
            disabled = mode == 2;
            group = mode == 3;
            send();
            check(merged == mode + 1 && !RadioFeed.sharing(), "audio sent to restricted channel");
            muted = disconnected = disabled = group = false;
        }
        RadioFeed.clear();
        receive(32);
        check(filtered == null && Signals.channels.isEmpty(), "range limit");
        disconnected = true;
        receive(4);
        check(filtered == null && Signals.channels.isEmpty(), "disconnected listener");
        disconnected = false;
        receive(4);
        check(Signals.channels.get(speaker).last > 0, "active portrait");
        check(radio ? filtered != null && filtered.length == 960 && filtered[0] != 3000 : filtered == null,
                "radio effect toggle");
        System.out.println("PASS voice API, radio=" + radio + ", four channel guards, 44.1k stereo to 48k mono");
    }

    public static void main(String[] args) {
        new RadioChecks().verify(Boolean.parseBoolean(args[0]));
    }
}
