package dev.mike.memory.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;


/**
 * Session memory with automatic compaction.
 *
 * <p>Same persisted-session behavior as {@link ChatController}, but the history is no longer
 * replayed verbatim forever. Once a session passes 3 turns, the advisor compacts the
 * conversation: older turns are replaced by a summary and only the most recent 3 turns are
 * kept intact.
 * This keeps the prompt bounded (cost/latency) while preserving the gist of earlier turns.
 *
 * <p>The trade-off is fidelity: exact details from compacted turns may disappear. Nothing
 * here can bring them back, so the model has to rely on the summary. {@link RecallController}
 * shows the same idea plus a search tool that can recover those details.
 */
@RestController
public class CompactionController {

    private final ChatClient chatClient;

    public CompactionController(ChatClient.Builder builder, SessionService sessionService) {
        this.chatClient = builder
        .defaultAdvisors(SessionAdvisors.builder(sessionService)
                            // Compact once a session reaches 3 turns, keep the last 3 turns
                            // verbatim, and summarize everything older.
                            .compaction(new TurnCountTrigger(3), WindowCompactionStrategy.builder().lastTurns(3).build()).build())
        .build();
    }


    @PostMapping("/compact/{sessionId}")
    public String chat(@PathVariable String sessionId, @RequestBody String entity) {
        return chatClient.prompt()
                .user(entity)
                // Per-request session selection, as in ChatController.
                .advisors(SessionAdvisors.session(sessionId))
                .call()
                .content();
    }
    
}
