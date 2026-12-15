package dev.factions.war.ui;

import dev.factions.war.FactionsWar;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Clientbound screen data (spec 29). Pure strings/numbers: the mod adds no new
 * items or blocks, screens are rendered from code (spec 2.1). The kind field
 * doubles as the title lang key suffix "screen.factionswar.<kind>.title".
 */
public record FactionUiPayload(
        String kind,
        String title,
        List<String> lines,
        List<Dot> dots,
        List<WarLine> warLines) implements CustomPacketPayload {

    public static final Type<FactionUiPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(FactionsWar.MOD_ID, "ui"));

    public record Dot(int x, int z, int color, String label) {
    }

    public record WarLine(int x1, int z1, int x2, int z2, int color) {
    }

    public FactionUiPayload {
        kind = kind == null ? "" : kind;
        title = title == null ? "" : title;
        lines = lines == null ? List.of() : List.copyOf(lines);
        dots = dots == null ? List.of() : List.copyOf(dots);
        warLines = warLines == null ? List.of() : List.copyOf(warLines);
    }

    private static final StreamCodec<ByteBuf, Dot> DOT_CODEC = StreamCodec.of(
            (buf, dot) -> {
                buf.writeInt(dot.x());
                buf.writeInt(dot.z());
                buf.writeInt(dot.color());
                ByteBufCodecs.STRING_UTF8.encode(buf, dot.label());
            },
            buf -> new Dot(
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    ByteBufCodecs.STRING_UTF8.decode(buf)));

    private static final StreamCodec<ByteBuf, WarLine> WAR_LINE_CODEC = StreamCodec.of(
            (buf, line) -> {
                buf.writeInt(line.x1());
                buf.writeInt(line.z1());
                buf.writeInt(line.x2());
                buf.writeInt(line.z2());
                buf.writeInt(line.color());
            },
            buf -> new WarLine(
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt(),
                    buf.readInt()));

    public static final StreamCodec<ByteBuf, FactionUiPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, FactionUiPayload::kind,
            ByteBufCodecs.STRING_UTF8, FactionUiPayload::title,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), FactionUiPayload::lines,
            DOT_CODEC.apply(ByteBufCodecs.list()), FactionUiPayload::dots,
            WAR_LINE_CODEC.apply(ByteBufCodecs.list()), FactionUiPayload::warLines,
            FactionUiPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
