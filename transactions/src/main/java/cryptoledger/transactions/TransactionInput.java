package cryptoledger.transactions;

import java.io.Serializable;
import java.util.Objects;

/**
 * Entrée de transaction : elle dépense un UTXO existant.
 *
 * <p>Elle contient la référence de l'UTXO (txId, index) et le scriptSig fourni par
 * le dépenseur : {@code <signature> <pubKey>}.</p>
 */
public final class TransactionInput implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String prevTxId;     // transaction qui a créé l'UTXO
    private final int outputIndex;     // index de la sortie dans cette transaction
    private byte[] signature;          // rempli lors de la signature
    private byte[] publicKey;          // encodage X.509 de la clé publique

    /** Entrée non signée qui référence l'UTXO (prevTxId, outputIndex). */
    public TransactionInput(String prevTxId, int outputIndex) {
        this.prevTxId = Objects.requireNonNull(prevTxId, "prevTxId");
        if (outputIndex < 0) {
            throw new IllegalArgumentException("Index de sortie négatif : " + outputIndex);
        }
        this.outputIndex = outputIndex;
    }

    public String getPrevTxId() {
        return prevTxId;
    }

    public int getOutputIndex() {
        return outputIndex;
    }

    public OutPoint getOutPoint() {
        return new OutPoint(prevTxId, outputIndex);
    }

    public byte[] getSignature() {
        return signature == null ? null : signature.clone();
    }

    public byte[] getPublicKey() {
        return publicKey == null ? null : publicKey.clone();
    }

    public boolean isSigned() {
        return signature != null && publicKey != null;
    }

    /** Script de déverrouillage (phase 1 du P2PKH) : {@code <signature> <pubKey>}. */
    public Script getScriptSig() {
        if (!isSigned()) {
            return new Script(java.util.List.of());
        }
        return Script.p2pkhUnlock(signature, publicKey);
    }

    /** Appelée par {@link Transaction#signInput}. */
    void setScriptSig(byte[] signature, byte[] publicKey) {
        this.signature = signature.clone();
        this.publicKey = publicKey.clone();
    }

    @Override
    public String toString() {
        return "Input(" + getOutPoint() + (isSigned() ? ", signée)" : ", non signée)");
    }
}
