package dev.factions.war.member;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

/**
 * Registration point for data attachments. This is the world-data-based way to
 * mark ownership/membership on vanilla entities and later containers, instead of
 * adding new blocks or items (spec 2.1).
 */
public final class MembershipAttachments {

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, "factionswar");

    public static final Supplier<AttachmentType<FactionMembership>> FACTION_MEMBERSHIP =
            ATTACHMENT_TYPES.register(
                    "faction_membership",
                    () -> AttachmentType.builder(() -> FactionMembership.NONE)
                            .serialize(FactionMembership.CODEC)
                            .build());

    private MembershipAttachments() {
    }

    public static void register(IEventBus modEventBus) {
        ATTACHMENT_TYPES.register(modEventBus);
    }

    public static FactionMembership get(net.minecraft.world.entity.Entity entity) {
        return entity.getData(FACTION_MEMBERSHIP.get());
    }

    public static void set(net.minecraft.world.entity.Entity entity, FactionMembership membership) {
        entity.setData(FACTION_MEMBERSHIP.get(), membership);
    }
}
