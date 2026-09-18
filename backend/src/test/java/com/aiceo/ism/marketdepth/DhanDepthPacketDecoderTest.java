package com.aiceo.ism.marketdepth;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.junit.jupiter.api.Test;

class DhanDepthPacketDecoderTest {
    private final DhanDepthPacketDecoder decoder = new DhanDepthPacketDecoder();

    @Test
    void decodesStackedBidAndAskPackets() {
        byte[] bids = packet(DhanDepthPacketDecoder.BID_CODE, 2885, 2500.25, 1_200, 7);
        byte[] asks = packet(DhanDepthPacketDecoder.ASK_CODE, 2885, 2500.30, 900, 5);
        byte[] stacked = new byte[bids.length + asks.length];
        System.arraycopy(bids, 0, stacked, 0, bids.length);
        System.arraycopy(asks, 0, stacked, bids.length, asks.length);

        var packets = decoder.decode(stacked);

        assertThat(packets).hasSize(2);
        assertThat(packets.get(0).responseCode()).isEqualTo(DhanDepthPacketDecoder.BID_CODE);
        assertThat(packets.get(0).securityId()).isEqualTo(2885);
        assertThat(packets.get(0).levels().get(0).price()).isEqualByComparingTo("2500.25");
        assertThat(packets.get(0).levels().get(0).quantity()).isEqualTo(1_200);
        assertThat(packets.get(1).responseCode()).isEqualTo(DhanDepthPacketDecoder.ASK_CODE);
        assertThat(packets.get(1).levels().get(0).orders()).isEqualTo(5);
    }

    private byte[] packet(int responseCode, int securityId, double price, int quantity, int orders) {
        return ByteBuffer.allocate(28)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 28)
                .put((byte) responseCode)
                .put((byte) 1)
                .putInt(securityId)
                .putInt(1)
                .putDouble(price)
                .putInt(quantity)
                .putInt(orders)
                .array();
    }
}
