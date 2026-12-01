package cryptoledger.transactions;

import java.io.Serializable;
import java.util.Objects;

/**
 * Référence à une sortie de transaction : (identifiant de la transaction, index de la sortie).
 * Sert de clé dans l'ensemble des UTXO.
 */
public record OutPoint(String txId, int index) implements Serializable {

    public OutPoint {
        Objects.requireNonNull(txId, "txId");
        if (index < 0) {
            throw new IllegalArgumentException("Index de sortie négatif : " + index);
        }
    }

    @Override
    public String toString() {
        return txId.substring(0, Math.min(8, txId.length())) + "…:" + index;
    }
}
