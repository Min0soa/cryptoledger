package cryptoledger.wallet;

/** Levée quand le portefeuille ne possède pas assez d'UTXO pour payer le montant et les frais. */
public class InsufficientFundsException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public InsufficientFundsException(String message) {
        super(message);
    }
}
