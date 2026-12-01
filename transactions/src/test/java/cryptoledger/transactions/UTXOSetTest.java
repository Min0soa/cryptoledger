package cryptoledger.transactions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cryptoledger.crypto.CryptoUtils;
import java.security.KeyPair;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Tests du module 3 : transactions, UTXO set et règles de validation. */
class UTXOSetTest {

    private static final long BTC = Transaction.SATOSHIS_PER_BTC;

    private KeyPair alice;
    private KeyPair bob;
    private KeyPair mallory;
    private String adresseAlice;
    private String adresseBob;
    private String adresseCharlie;
    private UTXOSet utxos;
    private Transaction recompense;   // 50 BTC pour Alice

    @BeforeEach
    void preparer() {
        alice = CryptoUtils.generateKeyPair();
        bob = CryptoUtils.generateKeyPair();
        mallory = CryptoUtils.generateKeyPair();
        adresseAlice = CryptoUtils.publicKeyToAddress(alice.getPublic());
        adresseBob = CryptoUtils.publicKeyToAddress(bob.getPublic());
        adresseCharlie = CryptoUtils.publicKeyToAddress(CryptoUtils.generateKeyPair().getPublic());

        utxos = new UTXOSet();
        recompense = Transaction.coinbase(adresseAlice, 50 * BTC, 0);
        assertTrue(utxos.isValid(recompense));
        utxos.addTransaction(recompense);
    }

    /** Alice paie {@code montant} à {@code destinataire} et se rend la monnaie (frais éventuels). */
    private Transaction paiementAlice(String destinataire, long montant, long frais) {
        Transaction tx = new Transaction(
                List.of(new TransactionInput(recompense.getId(), 0)),
                List.of(new TransactionOutput(montant, destinataire),
                        new TransactionOutput(50 * BTC - montant - frais, adresseAlice)));
        tx.signAll(alice);
        return tx;
    }

    @Test
    @DisplayName("Coinbase : 50 BTC ajoutés au solde d'Alice")
    void coinbase() {
        assertEquals(50 * BTC, utxos.getBalance(adresseAlice));
        assertEquals(1, utxos.size());
        assertTrue(recompense.isCoinbase());
        // Deux récompenses identiques à des hauteurs différentes ont des id différents.
        assertNotEquals(recompense.getId(), Transaction.coinbase(adresseAlice, 50 * BTC, 1).getId());
    }

    @Test
    @DisplayName("Cas normal : Alice → Bob 10 BTC, monnaie rendue, soldes mis à jour")
    void depenseValide() {
        Transaction tx = paiementAlice(adresseBob, 10 * BTC, 0);
        assertTrue(utxos.isValid(tx));

        utxos.addTransaction(tx);
        assertEquals(40 * BTC, utxos.getBalance(adresseAlice));
        assertEquals(10 * BTC, utxos.getBalance(adresseBob));
        assertFalse(utxos.contains(new OutPoint(recompense.getId(), 0)), "UTXO dépensé retiré");
    }

    @Test
    @DisplayName("Frais = somme(entrées) − somme(sorties)")
    void frais() {
        Transaction tx = paiementAlice(adresseBob, 10 * BTC, BTC / 10);
        assertTrue(utxos.isValid(tx));
        assertEquals(BTC / 10, tx.getFee(utxos));
        assertEquals(0, recompense.getFee(utxos));
    }

    @Test
    @DisplayName("Règle a) : UTXO inexistant refusé")
    void utxoInexistant() {
        Transaction tx = new Transaction(
                List.of(new TransactionInput("ab".repeat(32), 0)),
                List.of(new TransactionOutput(BTC, adresseBob)));
        tx.signAll(alice);
        assertFalse(utxos.isValid(tx));
    }

    @Test
    @DisplayName("Règle b) : sorties supérieures aux entrées refusées")
    void depenseTropElevee() {
        Transaction tx = new Transaction(
                List.of(new TransactionInput(recompense.getId(), 0)),
                List.of(new TransactionOutput(51 * BTC, adresseBob)));
        tx.signAll(alice);
        UTXOSet.ValidationResult resultat = utxos.validate(tx);
        assertFalse(resultat.valid());
        assertTrue(resultat.reason().contains("supérieures"));
    }

    @Test
    @DisplayName("Règle c) : Mallory ne peut pas dépenser l'UTXO d'Alice")
    void signatureDUnAutre() {
        Transaction tx = new Transaction(
                List.of(new TransactionInput(recompense.getId(), 0)),
                List.of(new TransactionOutput(50 * BTC, CryptoUtils.publicKeyToAddress(mallory.getPublic()))));
        tx.signAll(mallory);
        assertFalse(utxos.isValid(tx));

        Transaction nonSignee = new Transaction(
                List.of(new TransactionInput(recompense.getId(), 0)),
                List.of(new TransactionOutput(BTC, adresseBob)));
        assertFalse(utxos.isValid(nonSignee));
    }

    @Test
    @DisplayName("Règle c) : modifier une sortie après la signature invalide la transaction")
    void modificationApresSignature() {
        Transaction tx = paiementAlice(adresseBob, 10 * BTC, 0);
        tx.tamper();
        assertFalse(utxos.isValid(tx));
    }

    @Test
    @DisplayName("Double dépense : le même UTXO ne peut être dépensé deux fois")
    void doubleDepense() {
        Transaction versBob = paiementAlice(adresseBob, 10 * BTC, 0);
        Transaction versCharlie = paiementAlice(adresseCharlie, 10 * BTC, 0);
        assertTrue(utxos.isValid(versBob));
        assertTrue(utxos.isValid(versCharlie));   // chacune est valide seule

        utxos.addTransaction(versBob);
        UTXOSet.ValidationResult resultat = utxos.validate(versCharlie);
        assertFalse(resultat.valid());
        assertTrue(resultat.reason().contains("double dépense"));
    }

    @Test
    @DisplayName("Cas limite : même UTXO deux fois dans une transaction, sortie nulle, aucune entrée")
    void casLimites() {
        Transaction doublon = new Transaction(
                List.of(new TransactionInput(recompense.getId(), 0),
                        new TransactionInput(recompense.getId(), 0)),
                List.of(new TransactionOutput(100 * BTC, adresseBob)));
        doublon.signAll(alice);
        assertFalse(utxos.isValid(doublon));

        Transaction sortieNulle = paiementAlice(adresseBob, 0, 0);
        assertFalse(utxos.isValid(sortieNulle));

        Transaction sansEntree = new Transaction(List.of(), List.of(new TransactionOutput(BTC, adresseBob)));
        assertFalse(utxos.isValid(sansEntree));
    }

    @Test
    @DisplayName("Chaîne de transactions : Alice → Bob → Charlie")
    void enchainement() {
        Transaction versBob = paiementAlice(adresseBob, 10 * BTC, 0);
        utxos.addTransaction(versBob);

        Transaction versCharlie = new Transaction(
                List.of(new TransactionInput(versBob.getId(), 0)),
                List.of(new TransactionOutput(5 * BTC, adresseCharlie),
                        new TransactionOutput(5 * BTC, adresseBob)));
        versCharlie.signAll(bob);
        assertTrue(utxos.isValid(versCharlie));
        utxos.addTransaction(versCharlie);

        assertEquals(5 * BTC, utxos.getBalance(adresseBob));
        assertEquals(5 * BTC, utxos.getBalance(adresseCharlie));
        assertEquals(40 * BTC, utxos.getBalance(adresseAlice));
    }
}
