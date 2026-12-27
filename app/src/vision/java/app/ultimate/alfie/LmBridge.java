package app.ultimate.alfie;

import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Contents;
import com.google.ai.edge.litertlm.Conversation;
import com.google.ai.edge.litertlm.ConversationConfig;
import com.google.ai.edge.litertlm.Engine;
import com.google.ai.edge.litertlm.EngineConfig;
import com.google.ai.edge.litertlm.Message;
import com.google.ai.edge.litertlm.MessageCallback;
import com.google.ai.edge.litertlm.SamplerConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The model runner, spoken to from Java: it is built with a newer Kotlin than the app, which Java doesn't mind. Use it from one thread. */
public final class LmBridge implements AutoCloseable {
    /** Gets the answer as it grows; return false to stop. */
    public interface Heard { boolean on(String piece); }

    private final Engine engine;

    public LmBridge(String model, boolean gpu, String cache, int room) {
        engine = new Engine(new EngineConfig(model, gpu ? new Backend.GPU() : new Backend.CPU(), null, null, room, null, cache));
        engine.initialize();
    }

    /** [turns]: you, him, you, him. [cool]: always the likeliest word. */
    public String ask(String system, List<String> turns, String said, boolean cool, int most, long patience, Heard heard) throws Exception {
        List<Message> before = new ArrayList<>();
        for (int i = 0; i < turns.size(); i++) before.add(i % 2 == 0 ? Message.Companion.user(turns.get(i)) : Message.Companion.model(turns.get(i)));
        SamplerConfig how = cool ? new SamplerConfig(1, 1.0, 0.01, 1) : new SamplerConfig(40, 0.9, 0.7, (int) (System.nanoTime() & 0x7fffffff));
        ConversationConfig set = new ConversationConfig(Contents.Companion.of(system), before, Collections.emptyList(), how, false, null, Collections.<String, Object>singletonMap("enable_thinking", false), null, false, most);
        StringBuilder all = new StringBuilder(); CountDownLatch end = new CountDownLatch(1); Throwable[] bad = new Throwable[1]; boolean[] enough = new boolean[1];
        try (Conversation c = engine.createConversation(set)) {
            c.sendMessageAsync(said, new MessageCallback() {
                @Override public void onMessage(Message m) {
                    if (enough[0]) return;
                    String t = m.toString(); if (t.isEmpty()) return;
                    all.append(t); if (!heard.on(t)) { enough[0] = true; c.cancelProcess(); }
                }
                @Override public void onDone() { end.countDown(); }
                @Override public void onError(Throwable t) { bad[0] = t; end.countDown(); }
            });
            if (!end.await(patience, TimeUnit.MILLISECONDS)) { enough[0] = true; c.cancelProcess(); end.await(5, TimeUnit.SECONDS); }
        }
        if (bad[0] != null && !enough[0]) throw new Exception(bad[0]);
        return all.toString();
    }

    @Override public void close() { engine.close(); }
}
