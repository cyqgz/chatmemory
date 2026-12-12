package dev.mike.memory.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.ai.session.tool.SessionRecallTools;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Session memory with compaction plus tool-based recall.
 *
 * <p>Builds on {@link CompactionController} (persisted sessions + turn-based compaction) and
 * fixes its main weakness: content summarized away cannot be recovered. Here compaction is
 * more aggressive (only the last 2 turns stay verbatim) and {@link SessionRecallTools} is
 * registered, giving the model a conversation search tool. The system prompt tells the model
 * to use that tool when the user refers to something no longer visible.
 *
 * <p>Why the extra wiring matters:
 * <ul>
 *   <li>{@code sessionIdInToolContext(true)} passes the current session id into the tool
 *       context; without it the search tool does not know which conversation to search.</li>
 *   <li>The search tool queries the session repository, so compacted turns that were dropped
 *       from the prompt can still be found there.</li>
 * </ul>
 */
@RestController
public class RecallController {
    private final ChatClient chatClient;

    public RecallController(ChatClient.Builder builder, SessionService sessionService) {
        this.chatClient = builder
                // Compaction hides older turns from the model, so it must be told both that
                // this happens and how to look them up again.
                .defaultSystem(
                        """
                           Older parts of the conversation may be hidden from you.
                           If the user refers to something you can't see, use the conversation_search tool before answering.
                           Search with single keywords separated by comma, like: hotel, booked.
                        """)
                .defaultAdvisors(SessionAdvisors.builder(sessionService)
                        // Same trigger as CompactionController, but keep fewer turns (2), so
                        // more context is summarized and recall is exercised sooner.
                        .compaction(new TurnCountTrigger(3), WindowCompactionStrategy.builder().lastTurns(2).build())
                        // Required by SessionRecallTools to target the current session.
                        .sessionIdInToolContext(true)
                        .build())
                // Exposes conversation_search to the model as a callable tool.
                .defaultTools(SessionRecallTools.builder(sessionService).build())
                .build();
    }

    @PostMapping("/recall/{sessionId}")
    public String chat(@PathVariable String sessionId, @RequestBody String message){
        return chatClient.prompt()
                .user(message)
                .advisors(SessionAdvisors.session(sessionId))
                .call()
                .content();
    }
}
