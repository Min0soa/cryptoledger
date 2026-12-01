package cryptoledger.crypto;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Tests du module 1 : hachage, engagement, ECDSA et adresses. */
class CryptoUtilsTest {

    // ---------------- 1.1 Hachage ----------------

    @Test
    @DisplayName("SHA-256 : vecteur de test officiel (NIST) pour \"abc\"")
    void sha256VecteurConnu() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                CryptoUtils.sha256Hex("abc"));
    }

    @Test
    @DisplayName("SHA-256 : taille fixe de 32 octets, quelle que soit l'entrée (y compris vide)")
    void sha256TailleFixe() {
        assertEquals(32, CryptoUtils.sha256(new byte[0]).length);
        assertEquals(32, CryptoUtils.sha256("x".repeat(100_000).getBytes()).length);
        assertEquals(64, CryptoUtils.sha256Hex("").length());
    }

    @Test
    @DisplayName("SHA-256 : déterminisme")
    void sha256Deterministe() {
        assertEquals(CryptoUtils.sha256Hex("IFT605"), CryptoUtils.sha256Hex("IFT605"));
    }

    @Test
    @DisplayName("SHA-256 : effet avalanche (environ la moitié des bits changent)")
    void sha256EffetAvalanche() {
        byte[] a = CryptoUtils.sha256("IFT605".getBytes(StandardCharsets.UTF_8));
        byte[] b = CryptoUtils.sha256("IFT606".getBytes(StandardCharsets.UTF_8));
        int differents = HashPropertiesDemo.bitsDifferents(a, b);
        assertTrue(differents > 80 && differents < 176,
                "Bits différents attendus autour de 128, obtenu : " + differents);
    }

    @Test
    @DisplayName("SHA-256 : aucune collision parmi 10 000 entrées distinctes")
    void sha256SansCollision() {
        assertTrue(HashPropertiesDemo.aucuneCollision(10_000));
    }

    // ---------------- 1.2 Engagement ----------------

    @Test
    @DisplayName("Engagement : scénario pile ou face (Diapo 7)")
    void engagementPileOuFace() {
        String nonce = CryptoUtils.randomNonce();
        String commit = CryptoUtils.commit("PILE", nonce);

        assertTrue(CryptoUtils.verify(commit, "PILE", nonce));   // Alice révèle PILE : OK
        assertFalse(CryptoUtils.verify(commit, "FACE", nonce));  // tricherie : KO
    }

    @Test
    @DisplayName("Engagement : un autre nonce ne vérifie pas (liaison) et cache le message (dissimulation)")
    void engagementNonceDifferent() {
        String nonce1 = CryptoUtils.randomNonce();
        String nonce2 = CryptoUtils.randomNonce();
        assertNotEquals(nonce1, nonce2);

        String commit = CryptoUtils.commit("PILE", nonce1);
        assertFalse(CryptoUtils.verify(commit, "PILE", nonce2));
        // Le même message avec deux nonces donne deux engagements différents.
        assertNotEquals(commit, CryptoUtils.commit("PILE", nonce2));
    }

    // ---------------- 1.3 ECDSA ----------------

    @Test
    @DisplayName("ECDSA : signature valide pour \"hello\", refusée pour \"world\" (test de l'énoncé)")
    void signatureTestEnonce() {
        KeyPair kp = CryptoUtils.generateKeyPair();
        byte[] sig = CryptoUtils.sign("hello".getBytes(), kp.getPrivate());

        assertTrue(CryptoUtils.verify("hello".getBytes(), sig, kp.getPublic()));
        assertFalse(CryptoUtils.verify("world".getBytes(), sig, kp.getPublic()));
    }

    @Test
    @DisplayName("ECDSA : refus avec une autre clé publique ou une signature altérée")
    void signatureCasLimites() {
        KeyPair alice = CryptoUtils.generateKeyPair();
        KeyPair mallory = CryptoUtils.generateKeyPair();
        byte[] data = "10 BTC pour Bob".getBytes();
        byte[] sig = CryptoUtils.sign(data, alice.getPrivate());

        assertFalse(CryptoUtils.verify(data, sig, mallory.getPublic()));

        byte[] altere = sig.clone();
        altere[altere.length - 1] ^= 0x01;
        assertFalse(CryptoUtils.verify(data, altere, alice.getPublic()));
        assertFalse(CryptoUtils.verify(data, new byte[]{1, 2, 3}, alice.getPublic()));
    }

    @Test
    @DisplayName("Clé publique : encodage puis reconstruction")
    void clePubliqueAllerRetour() {
        KeyPair kp = CryptoUtils.generateKeyPair();
        assertEquals(kp.getPublic(), CryptoUtils.publicKeyFromBytes(kp.getPublic().getEncoded()));
        assertThrows(IllegalArgumentException.class,
                () -> CryptoUtils.publicKeyFromBytes(new byte[]{0, 1, 2}));
    }

    // ---------------- Adresses et Base58 ----------------

    @Test
    @DisplayName("Adresse = Base58(SHA-256(pk)) et décodage vers le condensé")
    void adresse() {
        KeyPair kp = CryptoUtils.generateKeyPair();
        String adresse = CryptoUtils.publicKeyToAddress(kp.getPublic());

        assertFalse(adresse.matches(".*[0OIl].*"), "Caractères interdits en Base58");
        assertArrayEquals(CryptoUtils.sha256(kp.getPublic().getEncoded()),
                CryptoUtils.addressToPublicKeyHash(adresse));
        assertNotEquals(adresse, CryptoUtils.publicKeyToAddress(CryptoUtils.generateKeyPair().getPublic()));
    }

    @Test
    @DisplayName("Base58 : octets nuls en tête et caractère invalide")
    void base58CasLimites() {
        byte[] donnees = {0, 0, 1, 2, 3};
        String encode = Base58.encode(donnees);
        assertTrue(encode.startsWith("11"));
        assertArrayEquals(donnees, Base58.decode(encode));
        assertEquals("1", Base58.encode(new byte[]{0}));
        assertThrows(IllegalArgumentException.class, () -> Base58.decode("0OIl"));
    }
}
