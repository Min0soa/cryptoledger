package cryptoledger.blockchain;

import cryptoledger.crypto.CryptoUtils;
import cryptoledger.transactions.Transaction;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Bloc : un en-tête et une liste de transactions.
 *
 * <p>La racine de Merkle de l'en-tête résume toutes les transactions. Le hachage
 * du bloc est SHA-256(SHA-256(en-tête)), comme dans Bitcoin ; le module 4 l'utilise
 * pour la condition de preuve de travail.</p>
 */
public final class Block implements Serializable {

    private static final long serialVersionUID = 1L;

    /** « previousHash » du bloc genesis : 64 zéros. */
    public static final String ZERO_HASH = "0".repeat(64);

    /** Version actuelle du format des blocs. */
    public static final int VERSION = 1;

    private final BlockHeader header;
    private final ArrayList<Transaction> transactions;   // ArrayList : sérialisable

    /** Nouveau bloc (difficulté 0) qui suit le bloc de hachage {@code previousHash}. */
    public Block(String previousHash, List<Transaction> transactions) {
        this(previousHash, transactions, 0);
    }

    /** Nouveau bloc avec la difficulté donnée ; le nonce est à 0, en attente du minage. */
    public Block(String previousHash, List<Transaction> transactions, int difficulty) {
        this(new BlockHeader(VERSION, previousHash,
                MerkleTree.ofTransactions(transactions).getMerkleRootHex(),
                System.currentTimeMillis(), difficulty, 0), transactions);
    }

    /** Bloc reconstruit à partir d'un en-tête existant (par exemple reçu du réseau). */
    public Block(BlockHeader header, List<Transaction> transactions) {
        this.header = Objects.requireNonNull(header, "header");
        this.transactions = new ArrayList<>(transactions);
    }

    /** Bloc genesis : premier bloc de la chaîne, sans prédécesseur. */
    public static Block genesis(List<Transaction> transactions, int difficulty) {
        return new Block(ZERO_HASH, transactions, difficulty);
    }

    public BlockHeader getHeader() {
        return header;
    }

    /** Transactions du bloc (liste non modifiable, mais les transactions restent les mêmes objets). */
    public List<Transaction> getTransactions() {
        return Collections.unmodifiableList(transactions);
    }

    /** Hachage du bloc : SHA-256(SHA-256(en-tête)), en hexadécimal. */
    public String computeHash() {
        return CryptoUtils.toHex(CryptoUtils.doubleSha256(header.toBytes()));
    }

    /** Racine de Merkle recalculée à partir des transactions actuelles. */
    public String computeMerkleRoot() {
        return MerkleTree.ofTransactions(transactions).getMerkleRootHex();
    }

    /** Vrai si les transactions correspondent toujours à la racine inscrite dans l'en-tête. */
    public boolean hasValidMerkleRoot() {
        return computeMerkleRoot().equals(header.getMerkleRoot());
    }

    /** Arbre de Merkle des transactions, pour produire des preuves d'appartenance. */
    public MerkleTree<Transaction> getMerkleTree() {
        return MerkleTree.ofTransactions(transactions);
    }

    @Override
    public String toString() {
        return "Block[" + computeHash().substring(0, 12) + "…, " + transactions.size()
                + " transaction(s), " + header + "]";
    }
}
