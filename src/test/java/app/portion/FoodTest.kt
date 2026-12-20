package app.portion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FoodTest {
    @Test fun portion() {
        val meal=Meal("Каша",125.0,98.0)
        assertEquals(123,meal.calories)
        assertEquals(listOf(meal),decode(encode(listOf(meal))))
        assertThrows(IllegalArgumentException::class.java) { Meal("Суп",0.0,5.0) }
    }
    @Test fun barcode() {
        val api=FoodApi {
            assertNull(it.token)
            200 to """{"product":{"product_name":"Молоко","nutriments":{"energy-kcal_100g":52}}}"""
        }
        assertEquals(52,api.product("12345678").calories)
    }
    @Test fun missing() {
        for(body in listOf("{}","""{"product":{"nutriments":{}}}"""))
            assertThrows(Problem::class.java) { FoodApi { 200 to body }.product("12345678") }
    }
    @Test fun errors() {
        for(code in listOf(401,402,429,500))
            assertThrows(Problem::class.java) { FoodApi { code to "" }.estimate("QQ==","mock") }
    }
    @Test fun photo() {
        val api=FoodApi {
            val body=JSONObject(it.body!!)
            assertEquals("deepseek-flash",body.getString("model"))
            assertEquals("mock",it.token)
            assertEquals("data:image/jpeg;base64,QQ==",body.getJSONArray("messages")
                .getJSONObject(0).getJSONArray("content").getJSONObject(1).getJSONObject("image_url").getString("url"))
            200 to """{"choices":[{"message":{"content":"{\"name\":\"Рис\",\"grams\":150,\"kcal\":180}"}}]}"""
        }
        assertEquals(Meal("Рис",150.0,120.0),api.estimate("QQ==","mock"))
    }
    @Test fun invalidPhotoResponse() {
        assertThrows(org.json.JSONException::class.java) { FoodApi { 200 to "{}" }.estimate("QQ==","mock") }
    }
}
