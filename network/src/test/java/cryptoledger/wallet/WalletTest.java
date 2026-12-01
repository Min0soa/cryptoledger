package cryptoledger.wallet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cryptoledger.transactions.Transaction;
import cryptoledger.transactions.UTXOSet;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Tests du portefeuille (module 5.2). */
class WalletTest {

    private static final long BTC = Transaction.SATOSHIS_PER_BTC;

    private UTXOSet utxos;
    private Wallet alice;
    private Wallet bob;
    private Wallet charlie;

    @BeforeEach
    void preparer() {
        utxos = new UTXOSet();
        alice = new Wallet("Alice", utxos);
        bob = new Wallet("Bob", utxos);
        charlie = new Wallet("Charlie", utxos);
        utxos.addTransaction(Transaction.coinbase(alice.getAddress(), 50 * BTC, 0));
    }

    @Test
    @DisplayName("Solde calculé à partir de l'UTXO set")
    void solde() {
        assertEquals(50 * BTC, alice.getBalance());
        assertEquals(0, bob.getBalance());
    }

    @Test
    @DisplayName("Alice → Bob 10 BTC : transaction valide, monnaie rendue, soldes à jour")
    void paiementAvecMonnaie() {
        Transaction tx = alice.createTransaction(bob.getAddress(), 10 * BTC);
        assertTrue(utxos.isValid(tx));
        assertEquals(2, tx.getOutputs().size());               // paiement + monnaie
        assertEquals(40 * BTC, tx.getOutputs().get(1).getAmount());

        utxos.addTransaction(tx);
        assertEquals(40 * BTC, alice.getBalance());
        assertEquals(10 * BTC, bob.getBalance());
    }

    @Test
    @DisplayName("Scénario de l'énoncé : Alice → Bob 10 BTC, puis Bob → Charlie 5 BTC avec frais")
    void enchainementAvecFrais() {
        utxos.addTransaction(alice.createTransaction(bob.getAddress(), 10 * BTC));

        Transaction versCharlie = bob.createTransaction(charlie.getAddress(), 5 * BTC, BTC / 100);
        assertTrue(utxos.isValid(versCharlie));
        assertEquals(BTC / 100, versCharlie.getFee(utxos));
        utxos.addTransaction(versCharlie);

        assertEquals(5 * BTC, charlie.getBalance());
        assertEquals(5 * BTC - BTC / 100, bob.getBalance());
    }

    @Test
    @DisplayName("Plusieurs UTXO et plusieurs adresses combinés pour un paiement")
    void plusieursUtxo() {
        String deuxiemeAdresse = alice.newAddress();
        utxos.addTransaction(Transaction.coinbase(deuxiemeAdresse, 50 * BTC, 1));
        assertEquals(100 * BTC, alice.getBalance());

        Transaction tx = alice.createTransaction(bob.getAddress(), 80 * BTC);
        assertEquals(2, tx.getInputs().size());
        assertTrue(utxos.isValid(tx));
    }

    @Test
    @DisplayName("Cas limites : solde insuffisant, montant nul, adresse invalide")
    void casLimites() {
        assertThrows(InsufficientFundsException.class,
                () -> alice.createTransaction(bob.getAddress(), 51 * BTC));
        assertThrows(InsufficientFundsException.class,
                () -> alice.createTransaction(bob.getAddress(), 50 * BTC, 1));
        assertThrows(IllegalArgumentException.class, () -> alice.createTransaction(bob.getAddress(), 0));
        assertThrows(IllegalArgumentException.class, () -> alice.createTransaction("adresse-invalide-0OIl", BTC));
    }

    @Test
    @DisplayName("Deux transactions avant confirmation : la seconde est une double dépense")
    void doubleDepense() {
        Transaction versBob = alice.createTransaction(bob.getAddress(), 10 * BTC);
        Transaction versCharlie = alice.createTransaction(charlie.getAddress(), 10 * BTC);
        utxos.addTransaction(versBob);
        assertFalse(utxos.isValid(versCharlie));
    }

    @Test
    @DisplayName("broadcast transmet la transaction au nœud ; erreur sans nœud")
    void diffusion() {
        Transaction tx = alice.createTransaction(bob.getAddress(), BTC);
        assertThrows(IllegalStateException.class, () -> alice.broadcast(tx));

        List<Transaction> diffusees = new ArrayList<>();
        alice.setBroadcaster(diffusees::add);
        alice.broadcast(tx);
        assertEquals(1, diffusees.size());
        assertSame(tx, diffusees.get(0));
    }
}
