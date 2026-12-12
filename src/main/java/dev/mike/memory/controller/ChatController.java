package dev.mike.memory.controller;

import java.util.List;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClient.AdvisorSpec;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;


/**
 * Baseline session-memory demo: the full conversation is persisted and replayed on every turn.
 *
 * <p>This is the "no memory management" case. Each prompt for a given {@code sessionId} loads
 * all previously stored turns and appends the new one, so the model always sees the complete
 * history. That is the most faithful behavior, but the prompt (and therefore cost/latency)
 * grows without bound as the conversation continues.
 *
 * <p>Compare with {@link CompactionController}, which summarizes older turns once the
 * conversation grows, and {@link RecallController}, which can search compacted history. The
 * three demo controllers are deliberately separate rather than one configurable endpoint:
 * advisors are fixed when the {@link ChatClient} is built, so each strategy needs its own
 * client.
 */
@RestController
public class ChatController {

    private final ChatClient chatClient;
    
    public ChatController(ChatClient.Builder builder, SessionService sessionService) {

        //List<Advisor> advisors = SessionAdvisors.builder(sessionService).build();

        // Registers the advisor that loads the stored conversation before the call and saves
        // the new turn afterwards. The concrete session id is supplied per request below, so
        // this one client can serve many independent conversations with fixed memory behavior.
        this.chatClient = builder
        .defaultAdvisors(SessionAdvisors.builder(sessionService).build())
        .build();
    }

    @PostMapping("/chat/{sessionId}")
    public String chat(@PathVariable String sessionId, @RequestBody String message) {
        return chatClient.prompt()
                .user(message)
                // Selects which conversation to load and append to; without it the advisor
                // would have no session history to replay.
                .advisors(SessionAdvisors.session(sessionId))
                .call()
                .content();
    }
}
