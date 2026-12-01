package cryptoledger.blockchain;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cryptoledger.crypto.CryptoUtils;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Tests de l'arbre de Merkle (module 2.1). */
class MerkleTreeTest {

    private static List<String> transactions(int n) {
        List<String> liste = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            liste.add("tx-" + i);
        }
        return liste;
    }

    @Test
    @DisplayName("Une seule feuille : la racine est le condensé de cette feuille")
    void uneFeuille() {
        MerkleTree<String> arbre = MerkleTree.ofStrings(List.of("tx-0"));
        assertArrayEquals(CryptoUtils.sha256("tx-0".getBytes(StandardCharsets.UTF_8)), arbre.getMerkleRoot());
        assertTrue(arbre.getMerkleProof(0).isEmpty());
    }

    @Test
    @DisplayName("Preuve valide pour chaque transaction, de 1 à 17 feuilles (pair et impair)")
    void preuvesValides() {
        for (int n = 1; n <= 17; n++) {
            MerkleTree<String> arbre = MerkleTree.ofStrings(transactions(n));
            for (int i = 0; i < n; i++) {
                List<byte[]> preuve = arbre.getMerkleProof(i);
                assertTrue(MerkleTree.verifyProof(arbre.getLeafHash(i), preuve, arbre.getMerkleRoot()),
                        "Preuve invalide pour la feuille " + i + " sur " + n);
                // Complexité O(log n) : la preuve contient ceil(log2(n)) condensés.
                int attendu = (int) Math.ceil(Math.log(n) / Math.log(2));
                assertEquals(attendu, preuve.size());
            }
        }
    }

    @Test
    @DisplayName("Nombre impair : la dernière feuille est dupliquée")
    void dernierDuplique() {
        MerkleTree<String> trois = MerkleTree.ofStrings(List.of("a", "b", "c"));
        MerkleTree<String> quatre = MerkleTree.ofStrings(List.of("a", "b", "c", "c"));
        assertArrayEquals(quatre.getMerkleRoot(), trois.getMerkleRoot());
    }

    @Test
    @DisplayName("Preuve refusée : transaction absente, mauvaise racine ou preuve altérée")
    void preuvesRefusees() {
        MerkleTree<String> arbre = MerkleTree.ofStrings(transactions(8));
        List<byte[]> preuve = arbre.getMerkleProof(3);
        byte[] intrus = MerkleTree.leafHash("tx-intrus".getBytes(StandardCharsets.UTF_8));

        assertFalse(MerkleTree.verifyProof(intrus, preuve, arbre.getMerkleRoot()));
        assertFalse(MerkleTree.verifyProof(arbre.getLeafHash(3), preuve,
                MerkleTree.ofStrings(transactions(9)).getMerkleRoot()));

        List<byte[]> alteree = new ArrayList<>(preuve);
        alteree.set(0, intrus);
        assertFalse(MerkleTree.verifyProof(arbre.getLeafHash(3), alteree, arbre.getMerkleRoot()));
        assertFalse(MerkleTree.verifyProof(null, preuve, arbre.getMerkleRoot()));
    }

    @Test
    @DisplayName("Modifier une transaction change la racine ; index hors limites refusé")
    void sensibiliteEtLimites() {
        List<String> txs = transactions(5);
        MerkleTree<String> original = MerkleTree.ofStrings(txs);
        txs.set(2, "tx-2-modifiée");
        assertNotEquals(original.getMerkleRootHex(), MerkleTree.ofStrings(txs).getMerkleRootHex());

        assertThrows(IndexOutOfBoundsException.class, () -> original.getMerkleProof(5));
        assertThrows(IndexOutOfBoundsException.class, () -> original.getMerkleProof(-1));
        assertEquals("0".repeat(64), MerkleTree.ofStrings(List.of()).getMerkleRootHex());
    }
}
