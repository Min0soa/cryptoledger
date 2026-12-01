package cryptoledger.transactions;

import cryptoledger.crypto.CryptoUtils;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Transaction du modèle UTXO.
 *
 * <p><b>Identifiant.</b> id = SHA-256(entrées + sorties). Les entrées sont prises
 * <i>sans</i> leurs signatures : une signature ECDSA est aléatoire, et l'inclure
 * changerait l'identifiant après la signature (malléabilité). C'est le même
 * choix que l'identifiant « txid » de SegWit dans Bitcoin.</p>
 *
 * <p><b>Signature.</b> Chaque entrée signe {@link #getSigningData()} : toutes les
 * entrées (références des UTXO) et toutes les sorties. Personne ne peut donc
 * modifier un montant ou un destinataire sans invalider les signatures.</p>
 *
 * <p><b>Transaction de récompense (coinbase).</b> Aucune entrée ; elle crée de
 * nouveaux bitcoins pour le mineur. La hauteur du bloc est incluse dans
 * l'identifiant pour que deux récompenses identiques aient des id différents.</p>
 */
public final class Transaction implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Nombre de satoshis dans 1 BTC. */
    public static final long SATOSHIS_PER_BTC = 100_000_000L;

    private final ArrayList<TransactionInput> inputs;     // ArrayList : sérialisable
    private final ArrayList<TransactionOutput> outputs;
    private final long coinbaseHeight;   // hauteur du bloc pour une coinbase, -1 sinon

    /** Transaction ordinaire (non signée) : on signe ensuite chaque entrée. */
    public Transaction(List<TransactionInput> inputs, List<TransactionOutput> outputs) {
        this(inputs, outputs, -1);
    }

    private Transaction(List<TransactionInput> inputs, List<TransactionOutput> outputs,
                        long coinbaseHeight) {
        this.inputs = new ArrayList<>(inputs);
        this.outputs = new ArrayList<>(outputs);
        this.coinbaseHeight = coinbaseHeight;
    }

    /** Transaction de récompense : {@code amount} satoshis créés pour {@code address}. */
    public static Transaction coinbase(String address, long amount, long blockHeight) {
        if (blockHeight < 0) {
            throw new IllegalArgumentException("Hauteur de bloc négative.");
        }
        return new Transaction(List.of(), List.of(new TransactionOutput(amount, address)),
                blockHeight);
    }

    // ------------------------------------------------------------------
    // Accès
    // ------------------------------------------------------------------

    public List<TransactionInput> getInputs() {
        return Collections.unmodifiableList(inputs);
    }

    public List<TransactionOutput> getOutputs() {
        return Collections.unmodifiableList(outputs);
    }

    public boolean isCoinbase() {
        return inputs.isEmpty() && coinbaseHeight >= 0;
    }

    /** Identifiant hexadécimal : SHA-256(entrées + sorties), sans les signatures. */
    public String getId() {
        return CryptoUtils.toHex(CryptoUtils.sha256(getSigningData()));
    }

    /** Somme des sorties, en satoshis. */
    public long getOutputTotal() {
        long total = 0;
        for (TransactionOutput sortie : outputs) {
            total = Math.addExact(total, sortie.getAmount());
        }
        return total;
    }

    /** Frais = somme(entrées) − somme(sorties), calculés à partir de l'ensemble des UTXO. */
    public long getFee(UTXOSet utxoSet) {
        return utxoSet.getFee(this);
    }

    // ------------------------------------------------------------------
    // Signature
    // ------------------------------------------------------------------

    /**
     * Signe l'entrée {@code index} avec la paire de clés qui possède l'UTXO dépensé.
     * Le scriptSig devient {@code <signature> <pubKey>}.
     */
    public void signInput(int index, KeyPair keyPair) {
        byte[] signature = CryptoUtils.sign(getSigningData(), keyPair.getPrivate());
        inputs.get(index).setScriptSig(signature, keyPair.getPublic().getEncoded());
    }

    /** Signe toutes les entrées avec la même paire de clés. */
    public void signAll(KeyPair keyPair) {
        for (int i = 0; i < inputs.size(); i++) {
            signInput(i, keyPair);
        }
    }

    /** Données signées : références des UTXO dépensés, sorties et hauteur de coinbase. */
    public byte[] getSigningData() {
        return serialiser(false);
    }

    /**
     * Encodage complet, signatures comprises. Sert de feuille dans l'arbre de Merkle
     * d'un bloc : modifier la moindre partie de la transaction change la racine.
     */
    public byte[] toBytes() {
        return serialiser(true);
    }

    private byte[] serialiser(boolean avecSignatures) {
        try (ByteArrayOutputStream octets = new ByteArrayOutputStream();
             DataOutputStream sortie = new DataOutputStream(octets)) {
            sortie.writeLong(coinbaseHeight);
            sortie.writeInt(inputs.size());
            for (TransactionInput entree : inputs) {
                sortie.writeUTF(entree.getPrevTxId());
                sortie.writeInt(entree.getOutputIndex());
                if (avecSignatures) {
                    ecrireOctets(sortie, entree.getSignature());
                    ecrireOctets(sortie, entree.getPublicKey());
                }
            }
            sortie.writeInt(outputs.size());
            for (TransactionOutput s : outputs) {
                sortie.writeLong(s.getAmount());
                sortie.writeUTF(s.getAddress());
            }
            sortie.flush();
            return octets.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void ecrireOctets(DataOutputStream sortie, byte[] donnees) throws IOException {
        if (donnees == null) {
            sortie.writeInt(-1);
        } else {
            sortie.writeInt(donnees.length);
            sortie.write(donnees);
        }
    }

    // ------------------------------------------------------------------
    // Test de la propriété tamper-evident (module 2)
    // ------------------------------------------------------------------

    /**
     * Modification frauduleuse simulée : ajoute 1 BTC à la première sortie.
     * <b>Utilisée seulement par les tests et la démonstration</b> (énoncé, module 2).
     */
    public void tamper() {
        if (outputs.isEmpty()) {
            throw new IllegalStateException("Aucune sortie à modifier.");
        }
        TransactionOutput premiere = outputs.get(0);
        outputs.set(0, new TransactionOutput(premiere.getAmount() + SATOSHIS_PER_BTC,
                premiere.getAddress()));
    }

    // ------------------------------------------------------------------
    // Affichage
    // ------------------------------------------------------------------

    /** Formate un montant en BTC, par exemple 1 000 000 000 satoshis → « 10 BTC ». */
    public static String formatBtc(long satoshis) {
        java.math.BigDecimal btc = java.math.BigDecimal.valueOf(satoshis, 8).stripTrailingZeros();
        return btc.toPlainString() + " BTC";
    }

    @Override
    public String toString() {
        String type = isCoinbase() ? "Coinbase" : "Tx";
        return type + "[" + getId().substring(0, 8) + "…, " + inputs.size() + " entrée(s), "
                + outputs + "]";
    }
}
