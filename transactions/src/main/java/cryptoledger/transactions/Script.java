package cryptoledger.transactions;

import cryptoledger.crypto.CryptoUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Script simplifié de Bitcoin : une suite d'éléments, chacun étant soit une
 * opération (OP_DUP, …), soit une donnée à empiler (signature, clé, condensé).
 */
public final class Script {

    /** Opérations supportées pour le script P2PKH (Diapo 11, Chap. 4). */
    public enum OpCode { OP_DUP, OP_HASH160, OP_EQUALVERIFY, OP_CHECKSIG }

    /** Élément d'un script : une opération ou une donnée (exactement l'un des deux). */
    public record Element(OpCode op, byte[] data) {

        public static Element op(OpCode op) {
            return new Element(op, null);
        }

        public static Element data(byte[] data) {
            return new Element(null, data.clone());
        }

        public boolean isOp() {
            return op != null;
        }

        @Override
        public String toString() {
            if (isOp()) {
                return op.name();
            }
            String hex = CryptoUtils.toHex(data);
            return "<" + (hex.length() > 16 ? hex.substring(0, 16) + "…" : hex) + ">";
        }
    }

    private final List<Element> elements;

    public Script(List<Element> elements) {
        this.elements = new ArrayList<>(elements);
    }

    public List<Element> getElements() {
        return Collections.unmodifiableList(elements);
    }

    /** Vrai si le script ne contient que des données (règle « push-only » du scriptSig). */
    public boolean isPushOnly() {
        return elements.stream().noneMatch(Element::isOp);
    }

    /** scriptPubKey P2PKH : {@code OP_DUP OP_HASH160 <condensé de l'adresse> OP_EQUALVERIFY OP_CHECKSIG}. */
    public static Script p2pkhLock(String address) {
        byte[] condense = CryptoUtils.addressToPublicKeyHash(address);
        return new Script(List.of(
                Element.op(OpCode.OP_DUP),
                Element.op(OpCode.OP_HASH160),
                Element.data(condense),
                Element.op(OpCode.OP_EQUALVERIFY),
                Element.op(OpCode.OP_CHECKSIG)));
    }

    /** scriptSig P2PKH : {@code <signature> <pubKey>}. */
    public static Script p2pkhUnlock(byte[] signature, byte[] publicKey) {
        return new Script(List.of(Element.data(signature), Element.data(publicKey)));
    }

    @Override
    public String toString() {
        return String.join(" ", elements.stream().map(Element::toString).toList());
    }
}
