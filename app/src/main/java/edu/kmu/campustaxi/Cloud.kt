package edu.kmu.campustaxi
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import com.google.gson.Gson
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import retrofit2.Retrofit
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import retrofit2.http.Query
interface BookingApi {
    @PUT("bookingRequests/{uid}/{id}.json")
    suspend fun create(@Path("uid") uid: String, @Path("id") id: String,
        @Query("auth") token: String, @Body body: Request): Request
    @GET("bookingRequests/{uid}/{id}.json")
    suspend fun read(@Path("uid") uid: String, @Path("id") id: String,
        @Query("auth") token: String): Response<Request?>
}
class Cloud(private val auth: FirebaseAuth, private val database: FirebaseDatabase, url: String) {
    private val api = Retrofit.Builder().baseUrl(url.trimEnd('/') + "/")
        .addConverterFactory(GsonConverterFactory.create()).build().create(BookingApi::class.java)
    private suspend fun token(uid: String): String {
        val user = requireNotNull(auth.currentUser) { "Sign in again" }
        check(user.uid == uid) { "Account changed" }
        return requireNotNull(user.getIdToken(false).await().token)
    }
    suspend fun submit(uid: String, id: String, request: Request) {
        val token = token(uid)
        // Every retry reads this stable ID first; no alternative ID on uncertainty.
        val response = api.read(uid, id, token)
        if (!response.isSuccessful) throw HttpException(response)
        val existing = response.body()
        if (existing != null) {
            check(existing == request) { "Request ID conflicts with stored data" }
            return
        }
        api.create(uid, id, token, request)
    }
    fun observe(uid: String, id: String): Flow<Trip?> = callbackFlow {
        val ref = database.getReference("trips").child(uid).child(id)
        val listener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                try {
                    val trip = s.getValue(Trip::class.java)
                    if (trip != null) {
                        require(trip.status in statuses)
                        require(trip.fareWon in 0..1000000)
                    }
                    trySend(trip)

                } catch (e: Exception) { close(e) }
            }
            override fun onCancelled(e: DatabaseError) { close(e.toException()) }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }
    suspend fun cancel(uid: String, id: String) {
        token(uid)
        val ref = database.getReference("cancellationRequests").child(uid).child(id)
        val existing = ref.get().await()
        if (!existing.exists()) ref.setValue(mapOf("reason" to "Passenger requested cancellation")).await()
    }
}
