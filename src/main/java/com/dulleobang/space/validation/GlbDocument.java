package com.dulleobang.space.validation;

import com.dulleobang.common.json.StrictJson;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.*;
import java.nio.charset.StandardCharsets;

record GlbDocument(JsonNode json, ByteBuffer binary) {
  byte[] encode(JsonNode document) {
    byte[] value = StrictJson.stringify(document).getBytes(StandardCharsets.UTF_8);
    int size = (value.length + 3) / 4 * 4;
    var payload = binary.duplicate();
    var output =
        ByteBuffer.allocate(28 + size + payload.remaining()).order(ByteOrder.LITTLE_ENDIAN);
    output
        .putInt(0x46546c67)
        .putInt(2)
        .putInt(output.capacity())
        .putInt(size)
        .putInt(0x4e4f534a)
        .put(value);
    while (output.position() < 20 + size) output.put((byte) 32);
    return output.putInt(payload.remaining()).putInt(0x004e4942).put(payload).array();
  }
}
