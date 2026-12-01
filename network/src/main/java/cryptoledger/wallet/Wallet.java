package cryptoledger.wallet;

import cryptoledger.crypto.CryptoUtils;
import cryptoledger.transactions.OutPoint;
import cryptoledger.transactions.Transaction;
import cryptoledger.transactions.TransactionInput;
import cryptoledger.transactions.TransactionOutput;
import cryptoledger.transactions.UTXOSet;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Portefeuille simple (module 5.2).
 *
 * <ul>
 *   <li>génère et conserve des paires de clés ECDSA (une adresse par paire) ;</li>
 *   <li>calcule le solde à partir de l'ensemble des UTXO local du nœud ;</li>
 *   <li>construit et signe une transaction à partir de ses UTXO, avec rendu de monnaie ;</li>
 *   <li>diffuse la transaction par l'intermédiaire du nœud P2P.</li>
 * </ul>
 *
 * <p>Le portefeuille ne retient pas les UTXO qu'il vient d'utiliser : deux appels
 * à {@link #createTransaction} avant la confirmation de la première transaction
 * dépensent les mêmes UTXO. La seconde est alors une double dépense, refusée par
 * {@link UTXOSet#isValid} ; c'est d'ailleurs ce qui permet de la simuler dans la démo.</p>
 */
public final class Wallet {

    private final String owner;
    private final UTXOSet utxoSet;
    private final Map<String, KeyPair> clesParAdresse = new LinkedHashMap<>();
    private TransactionBroadcaster broadcaster;

    /** Portefeuille relié à l'ensemble des UTXO du nœud ; une première adresse est créée. */
    public Wallet(String owner, UTXOSet utxoSet) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.utxoSet = Objects.requireNonNull(utxoSet, "utxoSet");
        newAddress();
    }

    public Wallet(String owner, UTXOSet utxoSet, TransactionBroadcaster broadcaster) {
        this(owner, utxoSet);
        this.broadcaster = broadcaster;
    }

    // ------------------------------------------------------------------
    // Clés et adresses
    // ------------------------------------------------------------------

    /** Génère une nouvelle paire de clés et retourne l'adresse correspondante. */
    public synchronized String newAddress() {
        KeyPair cles = CryptoUtils.generateKeyPair();
        String adresse = CryptoUtils.publicKeyToAddress(cles.getPublic());
        clesParAdresse.put(adresse, cles);
        return adresse;
    }

    /** Adresse principale : elle reçoit les paiements, la monnaie rendue et les récompenses. */
    public synchronized String getAddress() {
        return clesParAdresse.keySet().iterator().next();
    }

    public synchronized List<String> getAddresses() {
        return List.copyOf(clesParAdresse.keySet());
    }

    public synchronized boolean owns(String address) {
        return clesParAdresse.containsKey(address);
    }

    public String getOwner() {
        return owner;
    }

    public synchronized void setBroadcaster(TransactionBroadcaster broadcaster) {
        this.broadcaster = broadcaster;
    }

    // ------------------------------------------------------------------
    // Solde
    // ------------------------------------------------------------------

    /** Solde total de toutes les adresses du portefeuille, en satoshis. */
    public synchronized long getBalance() {
        long total = 0;
        for (String adresse : clesParAdresse.keySet()) {
            total = Math.addExact(total, utxoSet.getBalance(adresse));
        }
        return total;
    }

    // ------------------------------------------------------------------
    // Création de transactions
    // ------------------------------------------------------------------

    /** Paie {@code amount} satoshis à {@code toAddress}, sans frais. */
    public Transaction createTransaction(String toAddress, long amount) {
        return createTransaction(toAddress, amount, 0);
    }

    /**
     * Construit et signe une transaction qui paie {@code amount} satoshis à
     * {@code toAddress} et laisse {@code fee} satoshis de frais au mineur.
     *
     * @throws InsufficientFundsException si le solde ne couvre pas montant + frais
     */
    public synchronized Transaction createTransaction(String toAddress, long amount, long fee) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Le montant doit être positif.");
        }
        if (fee < 0) {
            throw new IllegalArgumentException("Les frais ne peuvent pas être négatifs.");
        }
        CryptoUtils.addressToPublicKeyHash(toAddress);   // lève une exception si l'adresse est invalide
        long besoin = Math.addExact(amount, fee);

        // 1. Choisir des UTXO jusqu'à couvrir montant + frais (on prend dans l'ordre).
        List<TransactionInput> entrees = new ArrayList<>();
        List<KeyPair> signataires = new ArrayList<>();
        long total = 0;
        for (Map.Entry<String, KeyPair> cle : clesParAdresse.entrySet()) {
            for (Map.Entry<OutPoint, TransactionOutput> utxo : utxoSet.getUTXOsFor(cle.getKey()).entrySet()) {
                if (total >= besoin) {
                    break;
                }
                OutPoint ref = utxo.getKey();
                entrees.add(new TransactionInput(ref.txId(), ref.index()));
                signataires.add(cle.getValue());
                total = Math.addExact(total, utxo.getValue().getAmount());
            }
        }
        if (total < besoin) {
            throw new InsufficientFundsException(owner + " : solde insuffisant ("
                    + Transaction.formatBtc(total) + " disponibles, "
                    + Transaction.formatBtc(besoin) + " demandés).");
        }

        // 2. Sorties : le paiement, puis la monnaie rendue s'il en reste.
        List<TransactionOutput> sorties = new ArrayList<>();
        sorties.add(new TransactionOutput(amount, toAddress));
        long monnaie = total - besoin;
        if (monnaie > 0) {
            sorties.add(new TransactionOutput(monnaie, getAddress()));
        }

        // 3. Signer chaque entrée avec la clé qui possède l'UTXO correspondant.
        Transaction tx = new Transaction(entrees, sorties);
        for (int i = 0; i < entrees.size(); i++) {
            tx.signInput(i, signataires.get(i));
        }
        return tx;
    }

    /** Diffuse la transaction au réseau P2P par l'intermédiaire du nœud. */
    public synchronized void broadcast(Transaction tx) {
        if (broadcaster == null) {
            throw new IllegalStateException("Aucun nœud n'est relié à ce portefeuille (setBroadcaster).");
        }
        broadcaster.broadcast(tx);
    }

    @Override
    public synchronized String toString() {
        return "Wallet[" + owner + ", " + getAddress() + ", solde = " + Transaction.formatBtc(getBalance()) + "]";
    }
}
