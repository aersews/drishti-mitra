package org.drishtimitra.app.vision;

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
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java bridge over `com.google.ai.edge.litertlm:litertlm-android:0.19.1`.
 *
 * Keeping the direct Kotlin-API calls in Java avoids Kotlin 2.2 compiler metadata-version
 * rejection against 0.19.1's Kotlin 2.4 bytecode metadata while preserving the full
 * LiteRT-LM runtime (including external TFLiteWeights used by SmolVLM2-500M and Gemma 4).
 */
final class OfficialLiteRtLmBridge {

    private OfficialLiteRtLmBridge() {
    }

    interface TokenListener {
        void onChunk(String text);
        void onDone();
        void onError(Throwable error);
    }

    interface BridgedConversation extends AutoCloseable {
        void sendMultimodalAsync(byte[] imagePngBytes, String prompt, TokenListener listener);
        void cancelProcess();
        @Override
        void close();
    }

    interface BridgedEngine extends AutoCloseable {
        void initialize();
        boolean isInitialized();
        BridgedConversation createConversation(int topK, double topP, double temperature);
        @Override
        void close();
    }

    private static Backend toBackend(String name) {
        if ("GPU".equalsIgnoreCase(name)) {
            return new Backend.GPU();
        }
        return new Backend.CPU();
    }

    static BridgedEngine createEngine(
        String modelPath,
        String backendName,
        String visionBackendName,
        int maxNumTokens,
        int maxNumImages,
        String cacheDir
    ) {
        EngineConfig config = new EngineConfig(
            modelPath,
            toBackend(backendName),
            toBackend(visionBackendName),
            null,
            maxNumTokens,
            maxNumImages,
            cacheDir
        );
        Engine engine = new Engine(config);
        return new BridgedEngine() {
            @Override
            public void initialize() {
                engine.initialize();
            }

            @Override
            public boolean isInitialized() {
                return engine.isInitialized();
            }

            @Override
            public BridgedConversation createConversation(int topK, double topP, double temperature) {
                SamplerConfig sampler = new SamplerConfig(topK, topP, temperature, 0);
                ConversationConfig convConfig = new ConversationConfig(
                    null,
                    Collections.emptyList(),
                    Collections.emptyList(),
                    sampler
                );
                Conversation conv = engine.createConversation(convConfig);
                return new BridgedConversation() {
                    @Override
                    public void sendMultimodalAsync(
                        byte[] imagePngBytes,
                        String prompt,
                        TokenListener listener
                    ) {
                        Contents contents = Contents.Companion.of(
                            new Content[] {
                                new Content.ImageBytes(imagePngBytes),
                                new Content.Text(prompt)
                            }
                        );
                        conv.sendMessageAsync(
                            contents,
                            new MessageCallback() {
                                @Override
                                public void onMessage(Message message) {
                                    if (message == null || message.getContents() == null) {
                                        return;
                                    }
                                    List<Content> parts = message.getContents().getContents();
                                    if (parts == null || parts.isEmpty()) {
                                        return;
                                    }
                                    StringBuilder sb = new StringBuilder();
                                    for (Content part : parts) {
                                        if (part instanceof Content.Text) {
                                            String t = ((Content.Text) part).getText();
                                            if (t != null && !t.isEmpty()) {
                                                sb.append(t);
                                            }
                                        }
                                    }
                                    if (sb.length() > 0) {
                                        listener.onChunk(sb.toString());
                                    }
                                }

                                @Override
                                public void onDone() {
                                    listener.onDone();
                                }

                                @Override
                                public void onError(Throwable throwable) {
                                    listener.onError(throwable);
                                }
                            }
                        );
                    }

                    @Override
                    public void cancelProcess() {
                        conv.cancelProcess();
                    }

                    @Override
                    public void close() {
                        conv.close();
                    }
                };
            }

            @Override
            public void close() {
                engine.close();
            }
        };
    }
}
