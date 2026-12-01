package cryptoledger.transactions;

import java.io.Serializable;
import java.util.Objects;

/**
 * Sortie de transaction : un montant (en satoshis) bloqué sur une adresse.
 *
 * <p>Le scriptPubKey est le script P2PKH standard construit à partir de l'adresse :
 * {@code OP_DUP OP_HASH160 <adresse> OP_EQUALVERIFY OP_CHECKSIG}.</p>
 */
public final class TransactionOutput implements Serializable {

    private static final long serialVersionUID = 1L;

    private final long amount;      // en satoshis
    private final String address;   // adresse Base58 du destinataire

    public TransactionOutput(long amount, String address) {
        if (amount < 0) {
            throw new IllegalArgumentException("Montant négatif : " + amount);
        }
        this.amount = amount;
        this.address = Objects.requireNonNull(address, "address");
    }

    public long getAmount() {
        return amount;
    }

    public String getAddress() {
        return address;
    }

    /** Script de verrouillage P2PKH de cette sortie. */
    public Script getScriptPubKey() {
        return Script.p2pkhLock(address);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TransactionOutput autre
                && amount == autre.amount && address.equals(autre.address);
    }

    @Override
    public int hashCode() {
        return Objects.hash(amount, address);
    }

    @Override
    public String toString() {
        return Transaction.formatBtc(amount) + " → " + address;
    }
}
