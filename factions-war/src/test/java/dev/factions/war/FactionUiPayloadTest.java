package dev.factions.war;

import dev.factions.war.ui.FactionUiPayload;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FactionUiPayloadTest {

    private FactionUiPayload roundtrip(FactionUiPayload payload) {
        var buf = Unpooled.buffer();
        FactionUiPayload.STREAM_CODEC.encode(buf, payload);
        return FactionUiPayload.STREAM_CODEC.decode(buf);
    }

    @Test
    void codecRoundtripsAllFields() {
        FactionUiPayload payload = new FactionUiPayload(
                "economy",
                "demo_a",
                List.of("Bread stock: 52, price: 3", "Tax rate: 10%"),
                List.of(new FactionUiPayload.Dot(100, -200, 0xFF00FF00, "demo_a"),
                        new FactionUiPayload.Dot(-50, 50, 0xFFCCCCCC, "demo_soc")),
                List.of(new FactionUiPayload.WarLine(100, -200, -50, 50, 0xFF3333)));
        FactionUiPayload out = roundtrip(payload);
        assertEquals(payload.kind(), out.kind());
        assertEquals(payload.title(), out.title());
        assertEquals(payload.lines(), out.lines());
        assertEquals(payload.dots(), out.dots());
        assertEquals(payload.warLines(), out.warLines());
        assertEquals(0xFF3333, out.warLines().get(0).color());
    }

    @Test
    void codecRoundtripsEmptyListsAndUnicode() {
        FactionUiPayload payload = new FactionUiPayload(
                "chronicle", "", List.of("day 3 [war_declared] faction.war_declared | demo_a, demo_soc"),
                List.of(), List.of());
        FactionUiPayload out = roundtrip(payload);
        assertEquals(List.of("day 3 [war_declared] faction.war_declared | demo_a, demo_soc"), out.lines());
        assertEquals(List.of(), out.dots());
        assertEquals(List.of(), out.warLines());

        FactionUiPayload russian = roundtrip(new FactionUiPayload(
                "social", "Демо-фракция", List.of("Хроника: день 1, смута 0%"), List.of(), List.of()));
        assertEquals("Демо-фракция", russian.title());
        assertEquals(List.of("Хроника: день 1, смута 0%"), russian.lines());
    }

    @Test
    void nullCollectionsBecomeEmpty() {
        FactionUiPayload payload = new FactionUiPayload("map", "x", null, null, null);
        assertEquals(List.of(), payload.lines());
        assertEquals(List.of(), payload.dots());
        assertEquals(List.of(), payload.warLines());
    }
}
