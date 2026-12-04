package com.saipramod.day11;

/**
 * The structured-output target. ChatClient's .entity(FeeExplanation.class)
 * appends this record's JSON schema to the prompt (via BeanOutputConverter)
 * and Jackson-parses the model's reply into these exact components.
 * If the model adds prose around the JSON, the parse throws — which is why
 * the system message says "Reply with JSON only, no prose."
 */
public record FeeExplanation(String method, double fee, String reason) {
}
