package tennacle.games.trial;

import io.github.term4.archipelago.testsupport.HeadlessServerTest;
import io.github.term4.polyp.MechanicsKeys;
import io.github.term4.polyp.MechanicsProfile;
import io.github.term4.polyp.platform.player.PacketDelay;
import io.github.term4.polyp.presets.Preset;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DelayTrialTest extends HeadlessServerTest {

    private static MechanicsProfile on(DelayTrial.Arm arm) {
        MechanicsProfile base = Preset.HYPIXEL.profile();
        MechanicsProfile.Builder b = base.toBuilder();
        if (arm.rules != null) arm.rules.apply(b, base);
        return b.build();
    }

    private static PacketDelay stream(MechanicsProfile p) {
        return p.get(MechanicsKeys.PLAYER).packetDelay.constantOrNull();
    }

    private static PacketDelay hits(MechanicsProfile p) {
        var hold = p.get(MechanicsKeys.DAMAGE).hitHold;
        return hold == null ? null : hold.constantOrNull();
    }

    @Test
    void eachSetupLands() {
        MechanicsProfile hit = on(DelayTrial.Arm.HIT);
        assertTrue(stream(hit).holdsNothing(), "the old version holds hits alone");
        assertEquals(PacketDelay.NEXT_PACKET, hits(hit));

        MechanicsProfile stream = on(DelayTrial.Arm.STREAM);
        assertEquals(PacketDelay.NAGLE, stream(stream));
        assertNull(hits(stream));

        MechanicsProfile none = on(DelayTrial.Arm.NONE);
        assertTrue(stream(none).holdsNothing());
        assertNull(hits(none));
    }
}
