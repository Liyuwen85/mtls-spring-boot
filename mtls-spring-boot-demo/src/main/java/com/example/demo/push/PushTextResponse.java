package com.example.demo.push;

import java.util.List;

public record PushTextResponse(
        boolean broadcast,
        String requestedChannelId,
        int payloadBytes,
        int targetedChannels,
        int acceptedChannels,
        List<PushDispatchResult> results) {
}
