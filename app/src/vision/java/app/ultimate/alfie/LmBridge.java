package app.ultimate.alfie;

import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Content;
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
    /** Talks that have read their instructions already and wait for a question, each good for one. About 40 MB each. */
    private final java.util.Map<String, Conversation> ready = new java.util.HashMap<>();

    /** [eyes]: whether it can be shown pictures too, which takes more memory. */
    public LmBridge(String model, boolean gpu, String cache, int room, boolean eyes) {
        engine = new Engine(new EngineConfig(model, gpu ? new Backend.GPU() : new Backend.CPU(), eyes ? (gpu ? new Backend.GPU() : new Backend.CPU()) : null, null, room, eyes ? 1 : null, cache));
        engine.initialize();
    }

    /** [turns]: you, him, you, him. [picture]: the path of one to look at, or null. [cool]: always the likeliest word. */
    public String ask(String system, List<String> turns, String said, String picture, boolean cool, int most, long patience, Heard heard) throws Exception {
        return answer(engine.createConversation(set(system, turns, cool, most, false)), said, picture, patience, heard);
    }

    /** Reads the instructions now, so the answer to the next question starts sooner. [slot]: what they are for; [key]: what exactly they were, so an old one is never used for something else. */
    public void prepare(String slot, String key, String system, List<String> turns, boolean cool, int most) {
        String name = slot + "\n" + key; if (ready.containsKey(name)) return;
        for (String k : new ArrayList<>(ready.keySet())) if (k.startsWith(slot + "\n")) ready.remove(k).close();
        ready.put(name, engine.createConversation(set(system, turns, cool, most, true)));
    }
    public boolean prepared(String slot, String key) { return ready.containsKey(slot + "\n" + key); }
    /** The answer of a prepared one, which is used up by it. */
    public String askPrepared(String slot, String key, String said, long patience, Heard heard) throws Exception { return answer(ready.remove(slot + "\n" + key), said, null, patience, heard); }

    private ConversationConfig set(String system, List<String> turns, boolean cool, int most, boolean ahead) {
        List<Message> before = new ArrayList<>();
        for (int i = 0; i < turns.size(); i++) before.add(i % 2 == 0 ? Message.Companion.user(turns.get(i)) : Message.Companion.model(turns.get(i)));
        SamplerConfig how = cool ? new SamplerConfig(1, 1.0, 0.01, 1) : new SamplerConfig(40, 0.9, 0.7, (int) (System.nanoTime() & 0x7fffffff));
        return new ConversationConfig(Contents.Companion.of(system), before, Collections.emptyList(), how, false, null, Collections.<String, Object>singletonMap("enable_thinking", false), null, ahead, most);
    }

    private String answer(Conversation talk, String said, String picture, long patience, Heard heard) throws Exception {
        StringBuilder all = new StringBuilder(); CountDownLatch end = new CountDownLatch(1); Throwable[] bad = new Throwable[1]; boolean[] enough = new boolean[1];
        try (Conversation c = talk) {
            c.sendMessageAsync(picture == null ? Contents.Companion.of(said) : Contents.Companion.of(new Content.ImageFile(picture), new Content.Text(said)), new MessageCallback() {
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

    @Override public void close() { for (Conversation c : ready.values()) try { c.close(); } catch (RuntimeException e) { /* It goes with the engine. */ } ready.clear(); engine.close(); }
}
