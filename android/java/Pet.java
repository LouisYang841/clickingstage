// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
import java.nio.charset.StandardCharsets;
import org.json.*;
final class Pet {
    JSONObject info;
    public void accept(int index, byte[] data) throws Exception {
        info = new JSONObject(new String(data, StandardCharsets.UTF_8));
    }
}
