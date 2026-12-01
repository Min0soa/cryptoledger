package cryptoledger.blockchain;

import cryptoledger.crypto.CryptoUtils;
import cryptoledger.transactions.Transaction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * Arbre de Merkle (Chap. 2, diapositives 10–15).
 *
 * <ul>
 *   <li>Feuilles : SHA-256 de chaque élément encodé.</li>
 *   <li>Nœud interne : SHA-256 de la concaténation de ses deux enfants.</li>
 *   <li>Nombre impair de nœuds à un niveau : le dernier est dupliqué.</li>
 * </ul>
 *
 * <p><b>Choix de conception.</b> La méthode demandée
 * {@code verifyProof(txHash, proof, root)} ne reçoit pas la position de la
 * feuille ; on ne sait donc pas si chaque voisin est à gauche ou à droite. Pour
 * cette raison, les deux enfants sont concaténés dans l'ordre croissant de leurs
 * octets avant d'être hachés (paire triée). La preuve et sa vérification restent
 * en O(log n).</p>
 *
 * @param <T> type des éléments (par exemple des transactions)
 */
public final class MerkleTree<T> {

    private static final byte[] RACINE_VIDE = new byte[CryptoUtils.SHA256_BYTES];

    /** niveaux.get(0) = feuilles ; dernier niveau = racine. */
    private final List<List<byte[]>> niveaux = new ArrayList<>();

    /**
     * Construit l'arbre.
     *
     * @param elements  éléments à résumer (une liste vide donne une racine de zéros)
     * @param encodeur  conversion d'un élément en octets avant le hachage
     */
    public MerkleTree(List<T> elements, Function<T, byte[]> encodeur) {
        List<byte[]> feuilles = new ArrayList<>();
        for (T element : elements) {
            feuilles.add(leafHash(encodeur.apply(element)));
        }
        niveaux.add(feuilles);

        // On remonte niveau par niveau jusqu'à n'avoir qu'un seul nœud.
        List<byte[]> courant = feuilles;
        while (courant.size() > 1) {
            List<byte[]> parent = new ArrayList<>();
            for (int i = 0; i < courant.size(); i += 2) {
                byte[] gauche = courant.get(i);
                byte[] droite = (i + 1 < courant.size()) ? courant.get(i + 1) : gauche; // duplication
                parent.add(hashPair(gauche, droite));
            }
            niveaux.add(parent);
            courant = parent;
        }
    }

    /** Arbre des transactions d'un bloc (feuille = SHA-256 de la transaction complète). */
    public static MerkleTree<Transaction> ofTransactions(List<Transaction> transactions) {
        return new MerkleTree<>(transactions, Transaction::toBytes);
    }

    /** Arbre de chaînes de caractères (UTF-8), pratique pour les tests et la démo. */
    public static MerkleTree<String> ofStrings(List<String> textes) {
        return new MerkleTree<>(textes, s -> s.getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------
    // Racine
    // ------------------------------------------------------------------

    public byte[] getMerkleRoot() {
        List<byte[]> dernier = niveaux.get(niveaux.size() - 1);
        return dernier.isEmpty() ? RACINE_VIDE.clone() : dernier.get(0).clone();
    }

    public String getMerkleRootHex() {
        return CryptoUtils.toHex(getMerkleRoot());
    }

    public int size() {
        return niveaux.get(0).size();
    }

    /** Condensé de la feuille {@code index}. */
    public byte[] getLeafHash(int index) {
        return niveaux.get(0).get(index).clone();
    }

    // ------------------------------------------------------------------
    // Preuve d'appartenance
    // ------------------------------------------------------------------

    /**
     * Preuve d'appartenance de l'élément {@code txIndex} : les voisins rencontrés
     * en remontant de la feuille vers la racine (log2(n) condensés).
     */
    public List<byte[]> getMerkleProof(int txIndex) {
        if (txIndex < 0 || txIndex >= size()) {
            throw new IndexOutOfBoundsException("Index hors de l'arbre : " + txIndex);
        }
        List<byte[]> preuve = new ArrayList<>();
        int index = txIndex;
        for (int n = 0; n < niveaux.size() - 1; n++) {
            List<byte[]> niveau = niveaux.get(n);
            int voisin = (index % 2 == 0) ? index + 1 : index - 1;
            if (voisin >= niveau.size()) {
                voisin = index;   // dernier nœud dupliqué : il est son propre voisin
            }
            preuve.add(niveau.get(voisin).clone());
            index /= 2;
        }
        return Collections.unmodifiableList(preuve);
    }

    /**
     * Vérifie qu'un condensé de feuille appartient à l'arbre de racine {@code root}.
     * Ne demande que la preuve (log2(n) condensés), pas l'arbre entier.
     */
    public static boolean verifyProof(byte[] txHash, List<byte[]> proof, byte[] root) {
        if (txHash == null || proof == null || root == null) {
            return false;
        }
        byte[] courant = txHash;
        for (byte[] voisin : proof) {
            courant = hashPair(courant, voisin);
        }
        return Arrays.equals(courant, root);
    }

    // ------------------------------------------------------------------
    // Fonctions de hachage
    // ------------------------------------------------------------------

    /** Condensé d'une feuille : SHA-256(données). */
    public static byte[] leafHash(byte[] donnees) {
        return CryptoUtils.sha256(donnees);
    }

    /** Condensé d'un nœud interne : SHA-256(min(a, b) || max(a, b)). */
    static byte[] hashPair(byte[] a, byte[] b) {
        boolean aDAbord = Arrays.compareUnsigned(a, b) <= 0;
        byte[] premier = aDAbord ? a : b;
        byte[] second = aDAbord ? b : a;
        byte[] concatenation = new byte[premier.length + second.length];
        System.arraycopy(premier, 0, concatenation, 0, premier.length);
        System.arraycopy(second, 0, concatenation, premier.length, second.length);
        return CryptoUtils.sha256(concatenation);
    }
}
