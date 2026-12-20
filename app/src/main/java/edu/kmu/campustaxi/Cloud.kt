package edu.kmu.campustaxi
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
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

data class CancellationRequest(val reason: String)

interface BookingApi {
    @PUT("bookingRequests/{uid}/{id}.json")
    suspend fun create(@Path("uid") uid: String, @Path("id") id: String,
        @Query("auth") token: String, @Body body: Request): Request
    @GET("bookingRequests/{uid}/{id}.json")
    suspend fun read(@Path("uid") uid: String, @Path("id") id: String,
        @Query("auth") token: String): Response<Request?>
    @GET("trips/{uid}/{id}.json")
    suspend fun readTrip(@Path("uid") uid: String, @Path("id") id: String,
        @Query("auth") token: String): Response<Trip?>
    @PUT("cancellationRequests/{uid}/{id}.json")
    suspend fun createCancellation(@Path("uid") uid: String, @Path("id") id: String,
        @Query("auth") token: String, @Body body: CancellationRequest): CancellationRequest
    @GET("cancellationRequests/{uid}/{id}.json")
    suspend fun readCancellation(@Path("uid") uid: String, @Path("id") id: String,
        @Query("auth") token: String): Response<CancellationRequest?>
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
    suspend fun readTrip(uid: String, id: String): Trip? {
        val response = api.readTrip(uid, id, token(uid))
        if (!response.isSuccessful) throw HttpException(response)
        return response.body()?.also(::validateTrip)
    }

    fun observe(uid: String, id: String): Flow<Trip?> = callbackFlow {
        val ref = database.getReference("trips").child(uid).child(id)
        val listener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                try {
                    val trip = s.getValue(Trip::class.java)?.also(::validateTrip)
                    trySend(trip)

                } catch (e: Exception) { close(e) }
            }
            override fun onCancelled(e: DatabaseError) { close(e.toException()) }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    private fun validateTrip(trip: Trip) {
        require(trip.status in statuses)
        require(trip.fareWon in 0..1000000)
    }
    suspend fun cancel(uid: String, id: String) {
        val token = token(uid)
        if (!hasCancellationRequest(uid, id, token)) {
            api.createCancellation(uid, id, token, CancellationRequest("Passenger requested cancellation"))
        }
    }

    suspend fun hasCancellationRequest(uid: String, id: String): Boolean =
        hasCancellationRequest(uid, id, token(uid))

    private suspend fun hasCancellationRequest(uid: String, id: String, token: String): Boolean {
        val response = api.readCancellation(uid, id, token)
        if (!response.isSuccessful) throw HttpException(response)
        return response.body() != null
    }
}
