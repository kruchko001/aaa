package com.astra.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.astra.content.Content;
import com.astra.content.Content.PageDef;
import com.astra.content.Content.TopicDef;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What the Encyclopedia tells has to be what the rules do. */
class EncyclopediaTest {
    private final Content content = VillageRulesTest.CONTENT;

    private List<Integer> numbers(String topic, String page) {
        TopicDef t = content.encyclopedia.stream().filter(o -> o.id.equals(topic)).findFirst().orElseThrow();
        return t.pages.stream().filter(o -> o.id.equals(page)).findFirst().orElseThrow().numbers;
    }

    /** Some numbers stand in the rules themselves and not in the content. */
    @Test
    void numbersOfTheRulesAreTold() {
        assertEquals(List.of(Growth.MOST_OFF, 100 - VillageRules.LEAST_TRAINING), numbers("museum", "battle-modifier-limits"));
        assertEquals(List.of(Growth.MOST_OFF, 100 - VillageRules.LEAST_TRAINING), numbers("council", "battle-modifier-limits"));
        assertEquals(List.of(Museum.BENEFITS), numbers("museum", "artifacts"));
        assertEquals(List.of(Museum.BENEFITS + 1), numbers("museum", "mythical-artifacts"));
        assertEquals(List.of(Council.FUSE), numbers("council", "fusion"));
        assertEquals(List.of(Manufactory.PLACES), numbers("manufactory", "munition-slots"));
        assertEquals(List.of(content.rules.mostStars()), numbers("war", "war-scoring"));
    }

    /** A topic belongs to the age in which its building can first be put up, or in which it begins. */
    @Test
    void topicsBeginWithTheirAge() {
        for (TopicDef t : content.encyclopedia) {
            assertTrue(t.era >= 1 && t.era <= content.eras.size(), t.id);
        }
        assertEquals(content.rules.detachments.era, content.encyclopedia.stream().filter(t -> t.id.equals("detachments")).findFirst().orElseThrow().era);
        assertEquals(content.daily.strikes.era, content.encyclopedia.stream().filter(t -> t.id.equals("strikes")).findFirst().orElseThrow().era);
    }

    @Test
    void everyPageCanBeFoundAndRead() {
        Set<String> topics = new HashSet<>();
        for (TopicDef t : content.encyclopedia) {
            assertTrue(topics.add(t.id), t.id);
            Set<String> pages = new HashSet<>();
            for (PageDef p : t.pages) {
                assertTrue(pages.add(p.id), t.id + "/" + p.id);
                assertTrue(!p.name.isEmpty() && !p.info.isEmpty(), t.id + "/" + p.id);
                for (int i = 0; i < p.numbers.size(); i++) {
                    assertTrue(p.info.contains("{" + i + "}"), t.id + "/" + p.id);
                }
            }
        }
    }
}
