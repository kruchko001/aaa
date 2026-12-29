-- A new town has no Farms and Caravans yet: they come with the third age. The welcome speaks of what is there.
UPDATE letter SET words =
  '{"en": ["Welcome to Astra", "Your town is small today. Build Houses, send your Citizens to the Fruit Trees and out hunting, and take one age after the other. Here is something to begin with."],
    "de": ["Willkommen bei Astra", "Deine Stadt ist heute noch klein. Baue Häuser, schicke deine Bürger zu den Obstbäumen und auf die Jagd und nimm ein Zeitalter nach dem anderen. Hier ist etwas für den Anfang."],
    "es": ["Te damos la bienvenida a Astra", "Tu ciudad todavía es pequeña. Construye Casas, envía a tus ciudadanos a los árboles frutales y de caza, y avanza era por era. Aquí tienes algo para empezar."],
    "fr": ["Bienvenue dans Astra", "Votre ville est encore petite. Construisez des Maisons, envoyez vos citoyens aux arbres fruitiers et à la chasse, et franchissez les âges un par un. Voici de quoi commencer."]}'
WHERE reader = 'all' AND newcomers AND JSON_UNQUOTE(JSON_EXTRACT(words, '$.en[0]')) = 'Welcome to Astra';
