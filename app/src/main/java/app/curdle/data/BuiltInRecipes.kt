package app.curdle.data

object BuiltInRecipes {
    val all = listOf(
        Recipe(
            id = "builtin-46", title = "4:6 Method", author = "Tetsu Kasuya",
            method = "Pour-over", doseG = 20f, waterG = 300, tempC = 93, grind = "Medium-coarse",
            steps = listOf(
                Step("Bloom/flavour pour 1", 60, 0), Step("Flavour pour 2", 120, 45),
                Step("Strength pour 1", 180, 90), Step("Strength pour 2", 240, 135),
                Step("Strength pour 3", 300, 175),
            ),
            notes = "Pours 1-2 shape sweetness/acidity; the rest set strength. Finish ~3:30.",
            builtIn = true,
        ),
        Recipe(
            id = "builtin-v60-hoffmann", title = "Ultimate V60", author = "James Hoffmann",
            method = "Pour-over", doseG = 30f, waterG = 500, tempC = 100, grind = "Medium-fine",
            steps = listOf(
                Step("Bloom, swirl", 60, 0), Step("Pour to 300 g", 300, 45), Step("Pour to 500 g", 500, 75),
            ),
            notes = "Stir gently after the last pour, then swirl. Target drawdown ~3:30.",
            builtIn = true,
        ),
        Recipe(
            id = "builtin-espresso", title = "Classic 1:2 Espresso", author = "Curdle",
            method = "Espresso", doseG = 18f, waterG = 36, tempC = 93, grind = "Fine",
            steps = listOf(Step("Pull to 36 g out", 36, 0)),
            notes = "Aim for 25-30 s. Faster = grind finer, slower = grind coarser.",
            builtIn = true,
        ),
        Recipe(
            id = "builtin-aeropress", title = "Simple AeroPress", author = "Curdle",
            method = "AeroPress", doseG = 15f, waterG = 225, tempC = 88, grind = "Medium",
            steps = listOf(Step("Pour all water", 225, 0), Step("Stir & steep", 225, 60), Step("Press", 225, 105)),
            notes = "Inverted. Press slowly for ~30 s.",
            builtIn = true,
        ),
    )
}
