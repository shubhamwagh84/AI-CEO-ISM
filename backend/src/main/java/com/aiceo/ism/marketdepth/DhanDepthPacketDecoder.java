package com.aiceo.ism.marketdepth;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

final class DhanDepthPacketDecoder {
    static final int BID_CODE = 41;
    static final int ASK_CODE = 51;
    private static final int HEADER_SIZE = 12;
    private static final int LEVEL_SIZE = 16;

    List<DecodedPacket> decode(byte[] message) {
        List<DecodedPacket> packets = new ArrayList<>();
        int offset = 0;
        while (offset + HEADER_SIZE <= message.length) {
            ByteBuffer header = ByteBuffer.wrap(message, offset, HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
            int packetLength = Short.toUnsignedInt(header.getShort());
            int responseCode = Byte.toUnsignedInt(header.get());
            int exchangeSegment = Byte.toUnsignedInt(header.get());
            long securityId = Integer.toUnsignedLong(header.getInt());
            long rowCount = Integer.toUnsignedLong(header.getInt());

            if (packetLength < HEADER_SIZE || offset + packetLength > message.length) {
                break;
            }
            if (responseCode == BID_CODE || responseCode == ASK_CODE) {
                int availableRows = (packetLength - HEADER_SIZE) / LEVEL_SIZE;
                int rows = (int) Math.min(Math.min(rowCount, availableRows), 200);
                List<DecodedLevel> levels = new ArrayList<>(rows);
                ByteBuffer payload = ByteBuffer.wrap(message, offset + HEADER_SIZE, rows * LEVEL_SIZE)
                        .order(ByteOrder.LITTLE_ENDIAN);
                for (int i = 0; i < rows; i++) {
                    double price = payload.getDouble();
                    long quantity = Integer.toUnsignedLong(payload.getInt());
                    long orders = Integer.toUnsignedLong(payload.getInt());
                    if (Double.isFinite(price) && price > 0 && quantity > 0) {
                        levels.add(new DecodedLevel(BigDecimal.valueOf(price), quantity, orders));
                    }
                }
                packets.add(new DecodedPacket(responseCode, exchangeSegment, securityId, levels));
            }
            offset += packetLength;
        }
        return packets;
    }

    record DecodedPacket(int responseCode, int exchangeSegment, long securityId, List<DecodedLevel> levels) {
    }

    record DecodedLevel(BigDecimal price, long quantity, long orders) {
    }
}
