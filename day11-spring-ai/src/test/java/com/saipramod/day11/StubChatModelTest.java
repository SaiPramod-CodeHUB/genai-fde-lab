package com.saipramod.day11;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The offline proof: no API key, no network, no tokens spent.
 * A stub ChatModel returns canned JSON; everything downstream of the model —
 * ChatClient, the advisor chain, BeanOutputConverter, the Jackson parse into
 * FeeExplanation — runs for real. If .entity() can parse THIS, the only thing
 * a live call adds is a real model's text in place of the canned text.
 */
class StubChatModelTest {

    @Test
    void structuredOutputParsesIntoRecord() {
        String cannedJson = """
                {"method":"CARD_INTERNATIONAL","fee":2.9,"reason":"International card payments carry cross-border processing costs."}
                """;
        ChatModel stub = mock(ChatModel.class);
        when(stub.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(cannedJson)))));

        ChatClient client = ChatClient.builder(stub).build();

        FeeExplanation result = client.prompt()
                .system("You explain payment fees in one sentence. Reply with JSON only, no prose.")
                .user(u -> u.text(FeeExplainerApp.USER_TEMPLATE)
                        .param("method", "CARD_INTERNATIONAL")
                        .param("amount", 1000)
                        .param("fee", 2.90))
                .call()
                .entity(FeeExplanation.class);

        assertEquals("CARD_INTERNATIONAL", result.method());
        assertEquals(2.9, result.fee());
    }
}
