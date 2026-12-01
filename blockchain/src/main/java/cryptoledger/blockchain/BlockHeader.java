package cryptoledger.blockchain;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.util.Objects;

/**
 * En-tête d'un bloc : version, hachage du bloc précédent, racine de Merkle,
 * horodatage et nonce (énoncé, 2.2).
 *
 * <p>Le champ {@code difficulty} s'ajoute aux champs demandés : il correspond au
 * champ « bits » de Bitcoin et permet au module 4 (consensus) de vérifier la
 * preuve de travail de chaque bloc après un ajustement de la difficulté.</p>
 *
 * <p>Seul le nonce est modifiable, car le mineur le fait varier.</p>
 */
public final class BlockHeader implements Serializable {

    private static final long serialVersionUID = 1L;

    private final int version;
    private final String previousHash;   // hexadécimal, 64 caractères
    private final String merkleRoot;     // hexadécimal, 64 caractères
    private final long timestamp;        // millisecondes depuis 1970
    private final int difficulty;        // nombre de zéros hexadécimaux exigés (module 4)
    private long nonce;

    public BlockHeader(int version, String previousHash, String merkleRoot,
                       long timestamp, int difficulty, long nonce) {
        this.version = version;
        this.previousHash = Objects.requireNonNull(previousHash, "previousHash");
        this.merkleRoot = Objects.requireNonNull(merkleRoot, "merkleRoot");
        this.timestamp = timestamp;
        this.difficulty = difficulty;
        this.nonce = nonce;
    }

    public int getVersion() {
        return version;
    }

    public String getPreviousHash() {
        return previousHash;
    }

    public String getMerkleRoot() {
        return merkleRoot;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public int getDifficulty() {
        return difficulty;
    }

    public long getNonce() {
        return nonce;
    }

    /** Utilisé par le mineur (module 4) pour chercher un hachage valide. */
    public void setNonce(long nonce) {
        this.nonce = nonce;
    }

    /** Encodage déterministe de l'en-tête : c'est ce qui est haché. */
    public byte[] toBytes() {
        try (ByteArrayOutputStream octets = new ByteArrayOutputStream();
             DataOutputStream sortie = new DataOutputStream(octets)) {
            sortie.writeInt(version);
            sortie.writeUTF(previousHash);
            sortie.writeUTF(merkleRoot);
            sortie.writeLong(timestamp);
            sortie.writeInt(difficulty);
            sortie.writeLong(nonce);
            sortie.flush();
            return octets.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String toString() {
        return "BlockHeader[v" + version + ", prev=" + abrege(previousHash)
                + ", merkle=" + abrege(merkleRoot) + ", ts=" + timestamp
                + ", diff=" + difficulty + ", nonce=" + nonce + "]";
    }

    private static String abrege(String hex) {
        return hex.length() > 10 ? hex.substring(0, 10) + "…" : hex;
    }
}
