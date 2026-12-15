package io.github.floatingpointmc.fpt.codec;

import io.github.floatingpointmc.fpt.codec.exceptions.DecodeException;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

final class EnumCodec<E extends Enum<E>> extends Codec<E> {
    private final Class<E> enumType;

    @SuppressWarnings("unchecked")
    public EnumCodec(Class<? extends Enum<?>> enumType) {
        super("fpt:enum");
        this.enumType = (Class<E>) enumType;
    }

    @Override
    public void encode(@NotNull ByteBuffer buf, @NotNull E value) {
        VarInt.writeVarInt(buf, value.ordinal());
    }

    @Override
    public @NotNull E decode(@NotNull ByteBuffer buf) throws DecodeException {
        int ordinal = VarInt.readVarInt(buf);

        E[] constants = enumType.getEnumConstants();

        if (ordinal < 0 || ordinal >= constants.length) {
            throw new DecodeException("Invalid ordinal " + ordinal
                    + " for enum " + enumType.getName());
        }

        return constants[ordinal];
    }
}