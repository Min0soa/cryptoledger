package cryptoledger.demo;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(30)
class DemoTest {
    @Test
    void course() {
        DoubleSpendDemo.main(new String[0]);
    }

    @Test
    void scenarioComplet() throws Exception {
        CryptoLedgerDemo.main(new String[0]);
    }

    @Test
    void portsLiberesApresScenario() throws Exception {
        CryptoLedgerDemo.main(new String[0]);
        for (int port = 6001; port <= 6004; port++) {
            try (var node = new cryptoledger.network.Node(port)) {
                assertEquals(port, node.getPort());
            }
        }
    }
}
