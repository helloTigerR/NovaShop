package com.novashop.payment.infrastructure.nonce;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** payment_callback_nonce 表映射，复合主键 (channel, nonce)。 */
@Getter
@Setter
@Entity
@Table(name = "payment_callback_nonce")
@IdClass(PaymentCallbackNonceJpaEntity.Key.class)
public class PaymentCallbackNonceJpaEntity {

    @Id
    @Column(name = "channel", length = 16)
    private String channel;

    @Id
    @Column(name = "nonce", length = 64)
    private String nonce;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public static class Key implements Serializable {
        private String channel;
        private String nonce;

        public Key() {
        }

        public Key(String channel, String nonce) {
            this.channel = channel;
            this.nonce = nonce;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Key key)) return false;
            return Objects.equals(channel, key.channel) && Objects.equals(nonce, key.nonce);
        }

        @Override
        public int hashCode() {
            return Objects.hash(channel, nonce);
        }
    }
}
