package com.example.data.model

data class ProductSuggestionItem(
    val name: String,
    val category: String,
    val isFromHistory: Boolean = false
)

object ProductSuggestionCatalog {

    private val curatedItems: List<ProductSuggestionItem> = listOf(
        // Dairy & Fresh
        ProductSuggestionItem("Amul Taaza Toned Milk 1L", "Dairy & Fresh"),
        ProductSuggestionItem("Amul Gold Full Cream Milk 1L", "Dairy & Fresh"),
        ProductSuggestionItem("Amul Butter Pasteurised 500g", "Dairy & Fresh"),
        ProductSuggestionItem("Amul Butter Pasteurised 100g", "Dairy & Fresh"),
        ProductSuggestionItem("Amul Malai Paneer 200g", "Dairy & Fresh"),
        ProductSuggestionItem("Amul Cheese Slices 200g", "Dairy & Fresh"),
        ProductSuggestionItem("Amul Masti Dahi 400g", "Dairy & Fresh"),
        ProductSuggestionItem("Amul Pure Ghee 1L", "Dairy & Fresh"),
        ProductSuggestionItem("Mother Dairy Full Cream Milk 1L", "Dairy & Fresh"),
        ProductSuggestionItem("Mother Dairy Classic Curd 400g", "Dairy & Fresh"),
        ProductSuggestionItem("Mother Dairy Paneer 200g", "Dairy & Fresh"),
        ProductSuggestionItem("Country Delight Cow Milk 500ml", "Dairy & Fresh"),
        ProductSuggestionItem("Britannia Whole Wheat Bread 400g", "Dairy & Fresh"),
        ProductSuggestionItem("Harvest Gold White Bread 400g", "Dairy & Fresh"),
        ProductSuggestionItem("Fresh Farm Eggs 12 Pack", "Dairy & Fresh"),
        ProductSuggestionItem("Fresh Farm Eggs 6 Pack", "Dairy & Fresh"),

        // Cooking Oils & Ghee
        ProductSuggestionItem("Fortune Kachi Ghani Mustard Oil 1L", "Staples"),
        ProductSuggestionItem("Fortune Sunlite Refined Sunflower Oil 1L", "Staples"),
        ProductSuggestionItem("Fortune Soya Health Refined Soyabean Oil 1L", "Staples"),
        ProductSuggestionItem("Dhara Kachi Ghani Mustard Oil 1L", "Staples"),
        ProductSuggestionItem("Saffola Gold Blended Edible Oil 1L", "Staples"),
        ProductSuggestionItem("Saffola Active Pro Weight Watchers Oil 1L", "Staples"),
        ProductSuggestionItem("Patanjali Cow Ghee 1L", "Staples"),
        ProductSuggestionItem("Gowardhan Pure Cow Ghee 1L", "Staples"),
        ProductSuggestionItem("Emami Healthy & Tasty Mustard Oil 1L", "Staples"),
        ProductSuggestionItem("Borges Extra Virgin Olive Oil 500ml", "Staples"),

        // Atta, Rice & Dal
        ProductSuggestionItem("Aashirvaad Shudh Chakki Atta 5kg", "Staples"),
        ProductSuggestionItem("Aashirvaad Shudh Chakki Atta 10kg", "Staples"),
        ProductSuggestionItem("Aashirvaad Select Sharbati Atta 5kg", "Staples"),
        ProductSuggestionItem("Aashirvaad Multigrain Atta 5kg", "Staples"),
        ProductSuggestionItem("Fortune Chakki Fresh Atta 5kg", "Staples"),
        ProductSuggestionItem("Pillsbury Chakki Fresh Atta 5kg", "Staples"),
        ProductSuggestionItem("India Gate Basmati Rice Classic 1kg", "Staples"),
        ProductSuggestionItem("India Gate Basmati Rice Classic 5kg", "Staples"),
        ProductSuggestionItem("Daawat Rozana Gold Basmati Rice 5kg", "Staples"),
        ProductSuggestionItem("Daawat Super Basmati Rice 1kg", "Staples"),
        ProductSuggestionItem("Tata Sampann Unpolished Toor Dal 1kg", "Staples"),
        ProductSuggestionItem("Tata Sampann Moong Dal 1kg", "Staples"),
        ProductSuggestionItem("Tata Sampann Chana Dal 1kg", "Staples"),
        ProductSuggestionItem("Tata Sampann Besan 500g", "Staples"),
        ProductSuggestionItem("Tata Salt Vacuum Evaporated 1kg", "Staples"),
        ProductSuggestionItem("Tata Salt Lite 1kg", "Staples"),
        ProductSuggestionItem("Madhur Pure Sugar 1kg", "Staples"),
        ProductSuggestionItem("Uttam Sulphurfree Sugar 5kg", "Staples"),
        ProductSuggestionItem("Rajdhani Besan 500g", "Staples"),
        ProductSuggestionItem("Rajdhani Poha 500g", "Staples"),
        ProductSuggestionItem("MDH Deggi Mirch 100g", "Staples"),
        ProductSuggestionItem("Everest Garam Masala 100g", "Staples"),
        ProductSuggestionItem("Catch Turmeric Powder 200g", "Staples"),

        // Fruits & Vegetables
        ProductSuggestionItem("Fresh Onion 1kg", "Groceries"),
        ProductSuggestionItem("Fresh Tomato Hybrid 1kg", "Groceries"),
        ProductSuggestionItem("Fresh Potato 1kg", "Groceries"),
        ProductSuggestionItem("Fresh Banana Robusta 6 pcs", "Groceries"),
        ProductSuggestionItem("Fresh Apple Shimla 1kg", "Groceries"),
        ProductSuggestionItem("Fresh Ginger 250g", "Groceries"),
        ProductSuggestionItem("Fresh Garlic 250g", "Groceries"),
        ProductSuggestionItem("Fresh Green Chilli 200g", "Groceries"),
        ProductSuggestionItem("Fresh Coriander Bunch", "Groceries"),
        ProductSuggestionItem("Fresh Paneer & Capsicum Combo", "Groceries"),
        ProductSuggestionItem("Fresh Lemon 6 pcs", "Groceries"),

        // Snacks, Noodles & Beverages
        ProductSuggestionItem("Maggi 2-Minute Masala Noodles 12 Pack", "Snacks & Drinks"),
        ProductSuggestionItem("Maggi 2-Minute Masala Noodles 4 Pack", "Snacks & Drinks"),
        ProductSuggestionItem("Yippee Magic Masala Noodles 4 Pack", "Snacks & Drinks"),
        ProductSuggestionItem("Parle-G Original Gluco Biscuits 800g", "Snacks & Drinks"),
        ProductSuggestionItem("Britannia Good Day Cashew Cookies 200g", "Snacks & Drinks"),
        ProductSuggestionItem("Britannia Marie Gold Biscuits 250g", "Snacks & Drinks"),
        ProductSuggestionItem("Sunfeast Dark Fantasy Choco Fills 300g", "Snacks & Drinks"),
        ProductSuggestionItem("Oreo Vanilla Creme Biscuits 120g", "Snacks & Drinks"),
        ProductSuggestionItem("Lay's India's Magic Masala Chips 50g", "Snacks & Drinks"),
        ProductSuggestionItem("Lay's Classic Salted Chips 50g", "Snacks & Drinks"),
        ProductSuggestionItem("Kurkure Masala Munch 75g", "Snacks & Drinks"),
        ProductSuggestionItem("Haldiram's Aloo Bhujia 400g", "Snacks & Drinks"),
        ProductSuggestionItem("Haldiram's Navratan Mix 400g", "Snacks & Drinks"),
        ProductSuggestionItem("Cadbury Dairy Milk Silk 60g", "Snacks & Drinks"),
        ProductSuggestionItem("Cadbury Bournvita Health Drink 500g", "Snacks & Drinks"),
        ProductSuggestionItem("Horlicks Classic Malt 500g", "Snacks & Drinks"),
        ProductSuggestionItem("Kellogg's Corn Flakes Original 475g", "Snacks & Drinks"),
        ProductSuggestionItem("Quaker Oats 1kg", "Snacks & Drinks"),
        ProductSuggestionItem("Saffola Masala Oats 500g", "Snacks & Drinks"),
        ProductSuggestionItem("Kissan Fresh Tomato Ketchup 950g", "Snacks & Drinks"),
        ProductSuggestionItem("Pintola All Natural Peanut Butter 1kg", "Snacks & Drinks"),
        ProductSuggestionItem("Tata Tea Gold 500g", "Snacks & Drinks"),
        ProductSuggestionItem("Tata Tea Premium 500g", "Snacks & Drinks"),
        ProductSuggestionItem("Brooke Bond Red Label Tea 500g", "Snacks & Drinks"),
        ProductSuggestionItem("Taj Mahal Tea 500g", "Snacks & Drinks"),
        ProductSuggestionItem("Nescafe Classic Instant Coffee 90g", "Snacks & Drinks"),
        ProductSuggestionItem("Bru Instant Coffee 100g", "Snacks & Drinks"),
        ProductSuggestionItem("Coca-Cola Soft Drink 750ml", "Snacks & Drinks"),
        ProductSuggestionItem("Coca-Cola Soft Drink 2.25L", "Snacks & Drinks"),
        ProductSuggestionItem("Thums Up Soft Drink 750ml", "Snacks & Drinks"),
        ProductSuggestionItem("Sprite Lime Flavoured 750ml", "Snacks & Drinks"),
        ProductSuggestionItem("Red Bull Energy Drink 250ml", "Snacks & Drinks"),
        ProductSuggestionItem("Real Mixed Fruit Juice 1L", "Snacks & Drinks"),
        ProductSuggestionItem("Tropicana Orange Juice 1L", "Snacks & Drinks"),
        ProductSuggestionItem("Bisleri Mineral Water 1L", "Snacks & Drinks"),

        // Home & Personal Care
        ProductSuggestionItem("Surf Excel Matic Top Load Liquid 2L", "Home & Care"),
        ProductSuggestionItem("Surf Excel Easy Wash Detergent 1kg", "Home & Care"),
        ProductSuggestionItem("Ariel Matic Front Load Detergent 2kg", "Home & Care"),
        ProductSuggestionItem("Tide Plus Jasmine & Rose 2kg", "Home & Care"),
        ProductSuggestionItem("Comfort After Wash Fabric Conditioner 860ml", "Home & Care"),
        ProductSuggestionItem("Vim Dishwash Liquid Gel Lemon 750ml", "Home & Care"),
        ProductSuggestionItem("Harpic Power Plus Toilet Cleaner 1L", "Home & Care"),
        ProductSuggestionItem("Lizol Disinfectant Floor Cleaner 2L", "Home & Care"),
        ProductSuggestionItem("Colin Glass Cleaner Spray 500ml", "Home & Care"),
        ProductSuggestionItem("Good Knight Gold Flash Liquid Refill 2 Pack", "Home & Care"),
        ProductSuggestionItem("Dettol Antiseptic Liquid 550ml", "Home & Care"),
        ProductSuggestionItem("Dettol Original Handwash Refill 750ml", "Home & Care"),
        ProductSuggestionItem("Dettol Original Bathing Soap 4 Pack", "Home & Care"),
        ProductSuggestionItem("Dove Cream Beauty Bathing Bar 4 Pack", "Home & Care"),
        ProductSuggestionItem("Dove Intense Repair Shampoo 650ml", "Home & Care"),
        ProductSuggestionItem("Head & Shoulders Cool Menthol Shampoo 650ml", "Home & Care"),
        ProductSuggestionItem("Clinic Plus Strong & Long Shampoo 650ml", "Home & Care"),
        ProductSuggestionItem("Parachute Pure Coconut Oil 500ml", "Home & Care"),
        ProductSuggestionItem("Colgate Strong Teeth Toothpaste 200g", "Home & Care"),
        ProductSuggestionItem("Colgate MaxFresh Peppermint Ice 150g", "Home & Care"),
        ProductSuggestionItem("Sensodyne Fresh Gel Toothpaste 150g", "Home & Care"),
        ProductSuggestionItem("Nivea Soft Light Moisturizer 200ml", "Home & Care"),
        ProductSuggestionItem("Vaseline Intensive Care Body Lotion 400ml", "Home & Care"),
        ProductSuggestionItem("Pampers All Round Protection Diapers L 46", "Home & Care"),
        ProductSuggestionItem("Whisper Ultra Clean Sanitary Pads XL 30", "Home & Care"),

        // Electronics & Accessories
        ProductSuggestionItem("boAt Airdopes 141 Bluetooth Earbuds", "Electronics"),
        ProductSuggestionItem("boAt Rockerz 255 Pro+ Neckband", "Electronics"),
        ProductSuggestionItem("OnePlus Bullets Wireless Z2", "Electronics"),
        ProductSuggestionItem("OnePlus Nord Buds 3", "Electronics"),
        ProductSuggestionItem("Realme Buds T300 TWS", "Electronics"),
        ProductSuggestionItem("JBL C100SI Wired Earphones", "Electronics"),
        ProductSuggestionItem("Apple 20W USB-C Power Adapter", "Electronics"),
        ProductSuggestionItem("Samsung 25W USB-C Fast Charger", "Electronics"),
        ProductSuggestionItem("Mi Power Bank 3i 20000mAh", "Electronics"),
        ProductSuggestionItem("Duracell Alkaline AA Batteries 8 Pack", "Electronics"),
        ProductSuggestionItem("Philips 9W LED Bulb Pack of 4", "Electronics"),
        ProductSuggestionItem("SanDisk Ultra 64GB USB Flash Drive", "Electronics")
    )

    fun suggest(
        rawQuery: String,
        recentHistory: List<SavedComparison> = emptyList(),
        maxResults: Int = 7
    ): List<ProductSuggestionItem> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return emptyList()

        val lowerQuery = query.lowercase()
        val tokens = lowerQuery.split(Regex("\\s+")).filter { it.isNotBlank() }

        val historyCandidates = recentHistory
            .map {
                ProductSuggestionItem(
                    name = it.query,
                    category = it.category,
                    isFromHistory = true
                )
            }
            .distinctBy { it.name.lowercase() }

        val combined = LinkedHashMap<String, ProductSuggestionItem>()
        historyCandidates.forEach { combined[it.name.lowercase()] = it }
        curatedItems.forEach { combined.putIfAbsent(it.name.lowercase(), it) }

        return combined.values
            .mapNotNull { item ->
                val score = scoreMatch(item, lowerQuery, tokens)
                if (score > 0) item to score else null
            }
            .sortedWith(
                compareByDescending<Pair<ProductSuggestionItem, Int>> { it.second }
                    .thenBy { it.first.name.length }
            )
            .take(maxResults)
            .map { it.first }
    }

    private fun scoreMatch(
        item: ProductSuggestionItem,
        lowerQuery: String,
        tokens: List<String>
    ): Int {
        val lowerName = item.name.lowercase()
        val lowerCategory = item.category.lowercase()
        val words = lowerName.split(Regex("[\\s\\-&/]+")).filter { it.isNotBlank() }

        val allTokensMatch = tokens.all { token ->
            lowerName.contains(token) || lowerCategory.contains(token)
        }
        if (!allTokensMatch) return 0

        var score = if (item.isFromHistory) 25 else 0
        when {
            lowerName == lowerQuery -> score += 200
            lowerName.startsWith(lowerQuery) -> score += 140
            words.any { it.startsWith(lowerQuery) } -> score += 105
            tokens.all { t -> words.any { it.startsWith(t) } } -> score += 85
            lowerName.contains(lowerQuery) -> score += 60
            else -> score += 35
        }
        return score
    }
}
