package cryptoledger.blockchain;

import cryptoledger.crypto.CryptoUtils;
import cryptoledger.transactions.ScriptInterpreter;
import cryptoledger.transactions.Transaction;
import cryptoledger.transactions.TransactionInput;
import cryptoledger.transactions.TransactionOutput;
import cryptoledger.transactions.UTXOSet;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;

/**
 * Démonstration des modules 1 à 3 (pour la présentation en classe et le rapport).
 *
 * <p>Lancer : {@code mvn -q -pl blockchain -am install -DskipTests} puis
 * {@code mvn -q -pl blockchain exec:java -Dexec.mainClass=cryptoledger.blockchain.FondationsDemo}</p>
 */
public final class FondationsDemo {

    private static final long BTC = Transaction.SATOSHIS_PER_BTC;

    private FondationsDemo() {
    }

    public static void main(String[] args) {
        KeyPair alice = CryptoUtils.generateKeyPair();
        String adresseAlice = CryptoUtils.publicKeyToAddress(alice.getPublic());
        String adresseBob = CryptoUtils.publicKeyToAddress(CryptoUtils.generateKeyPair().getPublic());
        String adresseCharlie = CryptoUtils.publicKeyToAddress(CryptoUtils.generateKeyPair().getPublic());

        titre("1. Engagement : pile ou face");
        String nonce = CryptoUtils.randomNonce();
        String commit = CryptoUtils.commit("PILE", nonce);
        System.out.println("Alice publie l'engagement : " + commit);
        System.out.println("Révélation « PILE » vérifiée : " + CryptoUtils.verify(commit, "PILE", nonce));
        System.out.println("Révélation « FACE » vérifiée : " + CryptoUtils.verify(commit, "FACE", nonce));

        titre("2. Transactions et UTXO");
        UTXOSet utxos = new UTXOSet();
        Transaction recompense = Transaction.coinbase(adresseAlice, 50 * BTC, 0);
        utxos.addTransaction(recompense);
        System.out.println("Récompense de 50 BTC pour Alice (" + adresseAlice + ")");

        Transaction versBob = new Transaction(
                List.of(new TransactionInput(recompense.getId(), 0)),
                List.of(new TransactionOutput(10 * BTC, adresseBob),
                        new TransactionOutput(40 * BTC, adresseAlice)));
        versBob.signAll(alice);

        System.out.println("\nExécution du script P2PKH de la transaction Alice → Bob :");
        List<String> trace = new ArrayList<>();
        ScriptInterpreter.execute(versBob.getInputs().get(0).getScriptSig(),
                recompense.getOutputs().get(0).getScriptPubKey(), versBob.getSigningData(), trace);
        trace.forEach(ligne -> System.out.println("  " + ligne));

        System.out.println("\nAlice → Bob (10 BTC) : " + utxos.validate(versBob).reason());
        utxos.addTransaction(versBob);
        System.out.println("Soldes : Alice = " + Transaction.formatBtc(utxos.getBalance(adresseAlice))
                + ", Bob = " + Transaction.formatBtc(utxos.getBalance(adresseBob)));

        Transaction versCharlie = new Transaction(
                List.of(new TransactionInput(recompense.getId(), 0)),
                List.of(new TransactionOutput(10 * BTC, adresseCharlie)));
        versCharlie.signAll(alice);
        System.out.println("Alice → Charlie avec le même UTXO : " + utxos.validate(versCharlie).reason());

        titre("3. Chaîne de blocs et propriété tamper-evident");
        Blockchain chaine = new Blockchain();
        Block genesis = Block.genesis(List.of(recompense), 0);
        Block bloc1 = new Block(genesis.computeHash(),
                List.of(Transaction.coinbase(adresseBob, 50 * BTC, 1), versBob));
        chaine.addBlock(genesis);
        chaine.addBlock(bloc1);
        System.out.println("Bloc #0 : " + genesis.computeHash());
        System.out.println("Bloc #1 : " + bloc1.computeHash()
                + "\n          previousHash = " + bloc1.getHeader().getPreviousHash());
        System.out.println("Chaîne valide : " + chaine.isValid());

        titre("4. Preuve de Merkle");
        MerkleTree<Transaction> arbre = bloc1.getMerkleTree();
        List<byte[]> preuve = arbre.getMerkleProof(1);
        System.out.println("Racine de Merkle du bloc #1 : " + bloc1.getHeader().getMerkleRoot());
        System.out.println("Preuve pour la transaction Alice → Bob : " + preuve.size() + " condensé(s)");
        System.out.println("Appartenance vérifiée : " + MerkleTree.verifyProof(
                MerkleTree.leafHash(versBob.toBytes()), preuve,
                CryptoUtils.fromHex(bloc1.getHeader().getMerkleRoot())));

        titre("5. Modification frauduleuse");
        genesis.getTransactions().get(0).tamper();
        System.out.println("La récompense du bloc #0 passe à 51 BTC.");
        System.out.println("Chaîne valide : " + chaine.isValid()
                + " (premier bloc invalide : #" + chaine.findFirstInvalidBlock() + ")");
    }

    private static void titre(String texte) {
        System.out.println("\n=== " + texte + " ===");
    }
}
