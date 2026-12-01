package cryptoledger.transactions;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cryptoledger.crypto.CryptoUtils;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Tests du script P2PKH (Diapo 11, Chap. 4). */
class ScriptInterpreterTest {

    private final KeyPair alice = CryptoUtils.generateKeyPair();
    private final String adresseAlice = CryptoUtils.publicKeyToAddress(alice.getPublic());
    private final byte[] message = "transaction à signer".getBytes();

    @Test
    @DisplayName("P2PKH valide : bonne clé et bonne signature")
    void scriptValide() {
        byte[] sig = CryptoUtils.sign(message, alice.getPrivate());
        Script scriptSig = Script.p2pkhUnlock(sig, alice.getPublic().getEncoded());
        List<String> trace = new ArrayList<>();

        assertTrue(ScriptInterpreter.execute(scriptSig, Script.p2pkhLock(adresseAlice), message, trace));
        assertTrue(trace.get(trace.size() - 1).startsWith("SUCCÈS"));
    }

    @Test
    @DisplayName("OP_EQUALVERIFY échoue : clé publique qui ne correspond pas à l'adresse")
    void mauvaiseCle() {
        KeyPair mallory = CryptoUtils.generateKeyPair();
        byte[] sig = CryptoUtils.sign(message, mallory.getPrivate());
        Script scriptSig = Script.p2pkhUnlock(sig, mallory.getPublic().getEncoded());
        List<String> trace = new ArrayList<>();

        assertFalse(ScriptInterpreter.execute(scriptSig, Script.p2pkhLock(adresseAlice), message, trace));
        assertTrue(trace.get(trace.size() - 1).contains("OP_EQUALVERIFY"));
    }

    @Test
    @DisplayName("OP_CHECKSIG échoue : signature d'un autre message")
    void mauvaiseSignature() {
        byte[] sig = CryptoUtils.sign("autre message".getBytes(), alice.getPrivate());
        Script scriptSig = Script.p2pkhUnlock(sig, alice.getPublic().getEncoded());
        assertFalse(ScriptInterpreter.execute(scriptSig, Script.p2pkhLock(adresseAlice), message));
    }

    @Test
    @DisplayName("Cas limites : scriptSig vide ou contenant une opération")
    void casLimites() {
        Script vide = new Script(List.of());
        assertFalse(ScriptInterpreter.execute(vide, Script.p2pkhLock(adresseAlice), message));

        Script avecOperation = new Script(List.of(Script.Element.op(Script.OpCode.OP_DUP)));
        assertFalse(ScriptInterpreter.execute(avecOperation, Script.p2pkhLock(adresseAlice), message));
    }
}
