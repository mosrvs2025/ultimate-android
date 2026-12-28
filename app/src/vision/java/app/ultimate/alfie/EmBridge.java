package app.ultimate.alfie;

import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.EmbeddingEngine;
import com.google.ai.edge.litertlm.EmbeddingEngineConfig;
import com.google.ai.edge.litertlm.EmbeddingOptions;
import com.google.ai.edge.litertlm.InputData;
import java.util.Collections;

/** Turns a sentence into numbers that are close when the meaning is. From Java for the same reason as LmBridge. Use it from one thread. */
public final class EmBridge implements AutoCloseable {
    private final EmbeddingEngine engine;
    private final EmbeddingOptions how = new EmbeddingOptions(true, true, 768);

    public EmBridge(String model, String cache) {
        engine = new EmbeddingEngine(new EmbeddingEngineConfig(model, new Backend.CPU(), null, null, cache, null, 256, null, null));
        engine.initialize();
    }
    /** Some writing takes many more pieces than its length says, and too many is an error, not a cut. The beginning then stands for the rest. */
    public float[] vector(String text) {
        try { return engine.computeEmbedding(Collections.singletonList(new InputData.Text(text)), how).getEmbedding(); }
        catch (RuntimeException e) { if (text.length() < 24) throw e; return vector(text.substring(0, text.offsetByCodePoints(0, text.codePointCount(0, text.length()) / 2))); }
    }
    @Override public void close() { engine.close(); }
}
