package dev.flowtype.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SpokenListsTest {
    private fun same(text: String) = assertEquals(text, SpokenLists.format(text))

    @Test fun itemsCountedOffBecomeANumberedList() {
        assertEquals("Things to buy:\n1. Milk\n2. Eggs\n3. Bread", SpokenLists.format("Things to buy. One, milk. Two, eggs. Three, bread."))
        assertEquals("as the model may join them", "Things to buy:\n1. Milk\n2. Eggs\n3. Bread", SpokenLists.format("Things to buy: one, milk, two, eggs, three, bread."))
        assertEquals("I need to do three things today.\n1. Call the bank.\n2. Email Sam about the invoice.\n3. Book the flight to Denver.",
            SpokenLists.format("I need to do three things today. First, call the bank. Second, email Sam about the invoice. Third, book the flight to Denver."))
        assertEquals("To-do list:\n1. Take out the trash\n2. Fold the laundry\n3. Water the plants",
            SpokenLists.format("To-do list: first, take out the trash; second, fold the laundry; third, water the plants."))
        assertEquals("For the trip we need\n1. Sunscreen\n2. Bug spray\n3. A first aid kit",
            SpokenLists.format("For the trip we need number one sunscreen, number two bug spray, and number three a first aid kit."))
        assertEquals("There are two reasons I can't come.\n1. I have to work late.\n2. My car is in the shop.",
            SpokenLists.format("There are two reasons I can't come. Firstly, I have to work late. Secondly, my car is in the shop."))
        assertEquals("Three steps:\n1. Preheat the oven to 350.\n2. Mix the batter.\n3. Bake for 20 minutes.",
            SpokenLists.format("Three steps. First, preheat the oven to 350. Second, mix the batter. Finally, bake for 20 minutes."))
        assertEquals("Here's the plan:\n1. Pick up the cake.\n2. Decorate the room.\n3. Hide before she gets home.",
            SpokenLists.format("Here's the plan. 1. Pick up the cake. 2. Decorate the room. 3. Hide before she gets home."))
    }

    @Test fun whatFollowsTheLastItemComesAfterTheList() {
        assertEquals("1. We need to fix the login bug.\n2. We should update the docs.\nThat's it for now.",
            SpokenLists.format("First, we need to fix the login bug. Second, we should update the docs. That's it for now."))
        assertEquals("Can you grab a few things?\n1. Paper towels\n2. Dish soap\nThanks.",
            SpokenLists.format("Can you grab a few things? One, paper towels. Two, dish soap. Thanks."))
        assertEquals("items of several sentences keep all that follows", "1. Call Dr. Lee. Ask about Monday.\n2. Email Sam. Then wait for him.",
            SpokenLists.format("First, call Dr. Lee. Ask about Monday. Second, email Sam. Then wait for him."))
    }

    @Test fun bulletsBecomeABulletedList() {
        assertEquals("Agenda for Monday:\n• Budget review\n• Hiring update\n• Launch date",
            SpokenLists.format("Agenda for Monday. Bullet, budget review. Bullet, hiring update. Bullet, launch date."))
        assertEquals("Notes from the call:\n• They want the demo by Friday.\n• Pricing is still open.\n• Maria will send the contract.",
            SpokenLists.format("Notes from the call. Bullet point, they want the demo by Friday. Next bullet, pricing is still open. Next bullet, Maria will send the contract."))
        assertEquals("the model's own stars", "Agenda:\n• Budget review\n• Hiring update", SpokenLists.format("Agenda:\n* Budget review\n* Hiring update"))
    }

    @Test fun aListAlreadyLaidOutStaysAsItIs() {
        same("Things to buy:\n1. Milk\n2. Eggs\n3. Bread")
        same("1. We need to fix the login bug.\n2. We should update the docs.\nThat's it for now.")
        assertEquals("\nThings to buy:\n1. Milk\n2. Eggs\n", SpokenLists.format("\nThings to buy. One, milk. Two, eggs.\n"))
    }

    @Test fun whatOnlyLooksLikeAListStays() {
        same("The first thing I noticed was the smell.")
        same("I have one dog, two cats and three fish.")
        same("At first I thought it was a joke, but on second thought it made sense.")
        same("One, two, three, go!")
        same("She finished first, and I came in second.")
        same("First, thank you all for coming tonight.")
        same("Can you send me three bullet points on the budget?")
        same("Second, we should update the docs. Third, ship it.")
        same("He's my number one fan, and she's my number two fan.")
        same("First-class tickets, second-hand bags.")
        same("I'll take one. Two is too many.")
        same("We leave at 10:30. 2. Then lunch.")
        same("Gate 1. 2 bags each.")
    }

    @Test fun anItemTakenBackIsReplaced() {
        assertEquals("Okay, packing list:\n1. Passport\n2. Charger\n3. Sunscreen",
            SpokenLists.format("Okay, packing list. One, passport. Two, charger. Three, sunglasses. No wait, three, sunscreen."))
        assertEquals("1. Call Sam\n2. Email the whole team",
            SpokenLists.format("First, call Sam. Second, email Lee. Sorry, second, email the whole team."))
        assertEquals("the number said again without taking anything back replaces nothing", "1. Buy two tickets\n2. Call Lee\nSecond, he never answers.",
            SpokenLists.format("First, buy two tickets. Second, call Lee. Second, he never answers."))
    }

    @Test fun piecesTheModelLaidOutItselfStillJoin() {
        assertEquals("Agenda for Monday:\n• Budget review\n• Hiring update\n• Launch date",
            SpokenLists.format(SpokenLists.join(listOf("Agenda for Monday:\n* Budget review\n* Hiring update", "Bullet, launch date."))))
        assertEquals("One piece. And the next.", SpokenLists.join(listOf("One piece.", "And the next.")))
        assertEquals("A line.\nThen text. More.", SpokenLists.join(listOf("A line.\nThen text.", "More.")))
        assertEquals("", SpokenLists.join(emptyList()))
    }

    @Test fun aLostCountingWordIsNoticed() {
        val given = "Here's the plan. 1. Pick up the cake. 2. Decorate the room. 3. Hide before she gets home."
        assertTrue(SpokenLists.lost(given, "Here's the plan. 1. Pick up the cake. Decorate the room. Hide before she gets home."))
        assertFalse(SpokenLists.lost(given, "Here's the plan:\n1. Pick up the cake.\n2. Decorate the room.\n3. Hide before she gets home."))
        assertTrue(SpokenLists.lost("Notes. Bullet point, the demo. Next bullet, pricing.", "Notes. The demo. Next bullet, pricing."))
        assertFalse("a stutter", SpokenLists.lost("Second, um, second, we wait.", "Second, we wait."))
        assertFalse(SpokenLists.lost("No list here.", "No list here."))
        // A time is no counting word (a correction on the Fold7 was thrown away for this "30.").
        assertFalse(SpokenLists.lost("My flight lands at 9:45, so I'll be there around 10:30. Actually, 11.", "My flight lands at 9:45, so I'll be there around 11."))
        assertFalse(SpokenLists.lost("It costs 12. 50 with tax. Maybe 30. Or more.", "It costs 12.50 with tax."))
    }

    /** The bench's look-alikes (eval/cleanup/spoken.jsonl): the rules alone change none of them. */
    @Test fun theRulesLeaveEveryLookAlikeAlone() {
        val cases = File("../eval/cleanup/spoken.jsonl").readLines().filter { it.isNotBlank() }.map(::JSONObject)
        val alike = cases.filter { it.getString("kind").startsWith("not-") }
        assertTrue(alike.size >= 15)
        for (case in alike) {
            val raw = case.getString("raw")
            assertEquals(case.getString("id"), raw, SpokenLists.format(SpokenCaps.write(SpokenMarks.write(raw)).text))
        }
    }

    /** And they alone get these right, with a model that changes nothing. */
    @Test fun theRulesAloneWriteTheClearCases() {
        val cases = File("../eval/cleanup/spoken.jsonl").readLines().filter { it.isNotBlank() }.map(::JSONObject).associateBy { it.getString("id") }
        for (id in listOf("sl01", "sl03", "sl05", "sl08", "sl10", "sl11", "sl12", "sp01", "sp02", "sp03", "sp04", "sp05", "sp06", "sp07", "sp08", "sp10", "sp13", "sp14", "sp17", "sc01", "sc02", "sc03", "sc06", "sc07", "sc08")) {
            val case = cases.getValue(id)
            assertEquals(id, case.getString("expected"), SpokenLists.format(SpokenCaps.write(SpokenMarks.write(case.getString("raw"))).text))
        }
    }

    /** The owner's pass, 2026-12-25: said without pauses. */
    @Test fun itemsCountedWithoutPausesAreAListUnlessTheyAreAmounts() {
        val list = "Things to buy:\n1. Milk\n2. Eggs\n3. Bread"
        assertEquals(list, SpokenLists.format("Things to buy: one milk, two eggs, three bread."))
        assertEquals(list, SpokenLists.format("Things to buy: one milk, two eggs, and three bread."))
        assertEquals(list, SpokenLists.format("Things to buy: one milk, two eggs and three bread."))
        assertEquals(list, SpokenLists.format("Things to buy. 1 milk, 2 eggs, 3 bread."))
        same("Things to buy: one melon, two eggs, three apples.")
        same("For breakfast: one egg, two pancakes, three strips of bacon.")
        same("Tables for: one person, two people, three people.")
        same("Trains leave at: one thirty, two fifteen, three forty.")
        same("The slots are: one PM, two PM, three PM.")
        same("One milk, two bread.")
        same("I bought one milk, two bread, three jam.")
        same("One of us, two of them, three of you.")
    }
}
