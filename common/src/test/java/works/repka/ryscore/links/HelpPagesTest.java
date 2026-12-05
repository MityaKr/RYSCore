package works.repka.ryscore.links;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 1.24: страницы-понятия без просмотрщика молчат, с ним уходят к нему. */
class HelpPagesTest {
    static final ResourceLocation FLOW = ResourceLocation.fromNamespaceAndPath("prolom", "flow");

    @AfterEach
    void reset() {
        HelpPages.provide(null);
    }

    @Test
    void withoutViewer() {
        assertFalse(HelpPages.present());
        assertFalse(HelpPages.exists(FLOW));
        assertNull(HelpPages.title(FLOW));
        assertFalse(HelpPages.open(FLOW));
    }

    @Test
    void withViewer() {
        ResourceLocation[] opened = new ResourceLocation[1];
        HelpPages.provide(new HelpPages.Provider() {
            @Override public boolean exists(ResourceLocation id) { return id.equals(FLOW); }
            @Override public Component title(ResourceLocation id) { return exists(id) ? Component.literal("Поток") : null; }
            @Override public boolean open(ResourceLocation id) { opened[0] = id; return exists(id); }
        });
        assertTrue(HelpPages.exists(FLOW));
        assertEquals("Поток", HelpPages.title(FLOW).getString());
        assertTrue(HelpPages.open(FLOW));
        assertEquals(FLOW, opened[0]);
        assertFalse(HelpPages.open(ResourceLocation.fromNamespaceAndPath("prolom", "shift")));
    }
}
