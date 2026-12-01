package cryptoledger.blockchain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cryptoledger.crypto.CryptoUtils;
import cryptoledger.transactions.Transaction;
import cryptoledger.transactions.TransactionInput;
import cryptoledger.transactions.TransactionOutput;
import java.security.KeyPair;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Tests des blocs et de la chaîne (module 2.2). */
class BlockchainTest {

    private static final long BTC = Transaction.SATOSHIS_PER_BTC;

    private Blockchain chain;
    private Block b1;
    private Block b2;
    private Transaction aliceVersBob;

    @BeforeEach
    void preparer() {
        KeyPair alice = CryptoUtils.generateKeyPair();
        String adresseAlice = CryptoUtils.publicKeyToAddress(alice.getPublic());
        String adresseBob = CryptoUtils.publicKeyToAddress(CryptoUtils.generateKeyPair().getPublic());

        Transaction recompense = Transaction.coinbase(adresseAlice, 50 * BTC, 0);
        aliceVersBob = new Transaction(
                List.of(new TransactionInput(recompense.getId(), 0)),
                List.of(new TransactionOutput(10 * BTC, adresseBob),
                        new TransactionOutput(40 * BTC, adresseAlice)));
        aliceVersBob.signAll(alice);

        chain = new Blockchain();
        b1 = Block.genesis(List.of(recompense), 0);
        b2 = new Block(b1.computeHash(), List.of(Transaction.coinbase(adresseBob, 50 * BTC, 1), aliceVersBob));
    }

    @Test
    @DisplayName("Test de l'énoncé : modification d'une transaction détectée")
    void testEnonceTamperEvident() {
        chain.addBlock(b1);
        chain.addBlock(b2);
        assertTrue(chain.isValid());                    // OK

        b1.getTransactions().get(0).tamper();           // modification frauduleuse
        assertFalse(chain.isValid());                   // chaîne corrompue détectée
        assertEquals(0, chain.findFirstInvalidBlock());
    }

    @Test
    @DisplayName("Modification dans le dernier bloc détectée à sa hauteur")
    void modificationDernierBloc() {
        chain.addBlock(b1);
        chain.addBlock(b2);
        b2.getTransactions().get(1).tamper();
        assertFalse(chain.isValid());
        assertEquals(1, chain.findFirstInvalidBlock());
    }

    @Test
    @DisplayName("Changer l'en-tête d'un bloc passé casse le lien avec le bloc suivant")
    void lienCasse() {
        chain.addBlock(b1);
        chain.addBlock(b2);
        b1.getHeader().setNonce(b1.getHeader().getNonce() + 1);   // le hachage de b1 change
        assertFalse(chain.isValid());
        assertEquals(1, chain.findFirstInvalidBlock());
    }

    @Test
    @DisplayName("Ajout refusé : mauvais previousHash, genesis manquant, racine de Merkle fausse")
    void ajoutsRefuses() {
        assertFalse(chain.addBlock(b2), "b2 ne peut pas être le premier bloc");
        assertTrue(chain.addBlock(b1));
        assertFalse(chain.addBlock(b1), "b1 ne suit pas b1");
        assertFalse(chain.addBlock(null));

        Block fauxRacine = new Block(new BlockHeader(Block.VERSION, b1.computeHash(), "ab".repeat(32),
                System.currentTimeMillis(), 0, 0), b2.getTransactions());
        assertFalse(chain.addBlock(fauxRacine));
        assertEquals(1, chain.size());
    }

    @Test
    @DisplayName("Accès : getBlock, getLatestBlock, chaîne vide, hachage stable")
    void acces() {
        assertNull(chain.getLatestBlock());
        assertTrue(chain.isValid(), "une chaîne vide est valide");

        chain.addBlock(b1);
        chain.addBlock(b2);
        assertSame(b1, chain.getBlock(0));
        assertSame(b2, chain.getLatestBlock());
        assertEquals(2, chain.size());
        assertEquals(b2.computeHash(), b2.computeHash());
        assertEquals(64, b2.computeHash().length());
        assertTrue(Blockchain.isValidChain(chain.getBlocks()));
    }

    @Test
    @DisplayName("Preuve de Merkle d'une transaction d'un bloc")
    void preuveDansUnBloc() {
        MerkleTree<Transaction> arbre = b2.getMerkleTree();
        byte[] feuille = MerkleTree.leafHash(aliceVersBob.toBytes());
        assertTrue(MerkleTree.verifyProof(feuille, arbre.getMerkleProof(1),
                CryptoUtils.fromHex(b2.getHeader().getMerkleRoot())));
    }
}
