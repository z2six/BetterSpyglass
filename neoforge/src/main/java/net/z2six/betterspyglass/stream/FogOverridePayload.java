package net.z2six.betterspyglass.stream;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.z2six.betterspyglass.Constants;

public record FogOverridePayload(boolean fogDisabled) implements CustomPacketPayload {
    public static final Type<FogOverridePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "fog_override"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FogOverridePayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL,
        FogOverridePayload::fogDisabled,
        FogOverridePayload::new
    );

    @Override
    public Type<FogOverridePayload> type() {
        return TYPE;
    }
}
