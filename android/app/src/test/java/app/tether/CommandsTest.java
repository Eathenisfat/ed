package app.tether;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CommandsTest {
    @Test
    public void clickUsesDotDecimalsAndButtonName() {
        assertEquals("{\"type\":\"click\",\"x\":0.2500,\"y\":1.0000,\"button\":\"right\"}",
                Commands.click(0.25f, 1.2f, true));
    }

    @Test
    public void textIsEscaped() {
        assertEquals("{\"type\":\"text\",\"text\":\"say \\\"hi\\\"\\n\\\\ok\"}",
                Commands.text("say \"hi\"\n\\ok"));
    }

    @Test
    public void controlCharactersBecomeUnicodeEscapes() {
        assertEquals("\"a\\u0001b\"", Commands.quote("a\u0001b"));
    }

    @Test
    public void scrollAndKey() {
        assertEquals("{\"type\":\"scroll\",\"notches\":-3}", Commands.scroll(-3));
        assertEquals("{\"type\":\"key\",\"key\":\"enter\"}", Commands.key("enter"));
    }

    @Test
    public void trailingSlashesAreRemoved() {
        assertEquals("https://x.workers.dev", RelayClient.trimSlash("https://x.workers.dev//"));
    }
}
