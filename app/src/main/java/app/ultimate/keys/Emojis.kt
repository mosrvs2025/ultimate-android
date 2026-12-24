package app.ultimate.keys

/** The emoji on the board, and the words that bring one up. */
object Emojis {
    val groups: List<Pair<String, List<String>>> = listOf(
        "Faces" to "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 🥲 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 🥸 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👻 👽 🤖",
        "People" to "👋 🤚 ✋ 🖖 👌 🤌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 👀 👁️ 🧠 👶 🧒 👦 👧 🧑 👨 👩 🧓 👴 👵 🙋 🤷 🤦 🙇 💃 🕺 🚶 🏃 👨‍👩‍👧 👨‍👩‍👧‍👦 👫 💏 💑",
        "Hearts" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💯 💢 💥 💫 💦 💨 🔥 ✨ ⭐ 🌟 ⚡ ☄️ 🎉 🎊 ✅ ❌ ❓ ❗ ⚠️ 🚫 💤",
        "Nature" to "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🦆 🦅 🦉 🐺 🐴 🦄 🐝 🦋 🐌 🐞 🐢 🐍 🐙 🦑 🦀 🐠 🐬 🐳 🦈 🐘 🌵 🎄 🌲 🌴 🌱 🍀 🍁 🌹 🌻 🌸 ☀️ 🌤️ ☁️ 🌧️ ⛈️ ❄️ ☃️ 🌈 🌙 🌍 🌊",
        "Food" to "🍏 🍎 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥝 🍅 🥑 🥕 🌽 🌶️ 🥔 🍞 🥐 🧀 🥚 🍳 🥞 🥓 🍔 🍟 🍕 🌭 🥪 🌮 🌯 🥗 🍝 🍜 🍣 🍤 🍚 🍦 🍩 🍪 🎂 🍰 🍫 🍬 🍿 ☕ 🍵 🥤 🍺 🍻 🥂 🍷 🍹",
        "Things" to "⚽ 🏀 🏈 ⚾ 🎾 🏐 🎮 🕹️ 🎲 🎯 🎵 🎶 🎤 🎧 🎸 🎹 🥁 🎬 📷 📱 💻 ⌚ 🔋 🔌 💡 🔦 🔧 🔨 🔒 🔑 🎁 📦 📅 📌 📎 ✏️ 📚 💰 💳 🚗 🚕 🚌 🚲 🏍️ ✈️ 🚀 🚢 🏠 🏢 🏥 🏖️ ⛺ 🗺️ ⏰ ⏳ 🛒 🏆 🥇 🏁",
    ).map { (n, s) -> n to s.split(' ') }

    private val words: Map<String, String> = ("happy 😊|smile 😊|love ❤️|heart ❤️|laugh 😂|haha 😂|lol 😂|lmao 🤣|sad 😢|cry 😭|crying 😭|angry 😡|mad 😡|cool 😎|wow 😮|thinking 🤔|think 🤔|sleep 😴|sleepy 😴|tired 🥱|sick 🤒|party 🥳|birthday 🎂|cake 🎂|congrats 🎉|congratulations 🎉|fire 🔥|dope 🔥|lit 🔥|thanks 🙏|thank 🙏|please 🙏|pray 🙏|yes ✅|done ✅|no ❌|ok 👌|okay 👌|good 👍|great 👍|bad 👎|clap 👏|hi 👋|hello 👋|hey 👋|bye 👋|strong 💪|gym 💪|eyes 👀|look 👀|brain 🧠|robot 🤖|alfie 🤖|ghost 👻|dead 💀|poop 💩|dance 💃|run 🏃|running 🏃|walk 🚶|steps 🚶|pizza 🍕|burger 🍔|taco 🌮|tacos 🌮|fries 🍟|sushi 🍣|pasta 🍝|salad 🥗|coffee ☕|tea 🍵|beer 🍺|wine 🍷|cheers 🍻|cookie 🍪|donut 🍩|chocolate 🍫|popcorn 🍿|apple 🍎|banana 🍌|avocado 🥑|dog 🐶|cat 🐱|bear 🐻|lion 🦁|monkey 🐵|unicorn 🦄|bee 🐝|honey 🍯|butterfly 🦋|octopus 🐙|shark 🦈|fish 🐠|flower 🌸|rose 🌹|tree 🌲|christmas 🎄|snow ❄️|rain 🌧️|storm ⛈️|sun ☀️|sunny ☀️|moon 🌙|star ⭐|rainbow 🌈|wave 🌊|beach 🏖️|music 🎵|song 🎶|sing 🎤|guitar 🎸|piano 🎹|movie 🎬|game 🎮|gaming 🎮|football 🏈|soccer ⚽|basketball 🏀|win 🏆|car 🚗|drive 🚗|driving 🚗|bike 🚲|plane ✈️|flight ✈️|rocket 🚀|launch 🚀|home 🏠|house 🏠|work 💼|phone 📱|computer 💻|watch ⌚|battery 🔋|idea 💡|light 💡|gift 🎁|present 🎁|money 💰|book 📚|photo 📷|camera 📷|time ⏰|alarm ⏰|calendar 📅|magic ✨|electric ⚡|power ⚡|boom 💥|hundred 💯").split('|').associate { it.substringBefore(' ') to it.substringAfter(' ') }
    fun of(word: String): String? = words[word.lowercase()]
}
