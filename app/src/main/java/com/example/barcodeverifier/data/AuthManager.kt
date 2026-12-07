package com.example.barcodeverifier.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class UserProfile(
    val employeeId: String,
    val name: String,
    val email: String,
    val password: String
)

class AuthManager(context: Context) {
    private val prefs = context.getSharedPreferences("auth_prefs", Context.MODE_PRIVATE)

    private val _isLoggedIn = MutableStateFlow(prefs.getBoolean("is_logged_in", false))
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _currentUser = MutableStateFlow(
        UserProfile(
            employeeId = prefs.getString("current_emp_id", "") ?: "",
            name = prefs.getString("current_name", "") ?: "",
            email = prefs.getString("current_email", "") ?: "",
            password = ""
        )
    )
    val currentUser: StateFlow<UserProfile> = _currentUser.asStateFlow()

    private fun getUsers(): MutableMap<String, UserProfile> {
        val jsonStr = prefs.getString("registered_users_json", "[]") ?: "[]"
        val map = mutableMapOf<String, UserProfile>()
        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val empId = obj.getString("employeeId")
                map[empId] = UserProfile(
                    employeeId = empId,
                    name = obj.optString("name"),
                    email = obj.optString("email"),
                    password = obj.optString("password")
                )
            }
        } catch (_: Exception) {}
        return map
    }

    private fun saveUsers(users: Map<String, UserProfile>) {
        val arr = JSONArray()
        for (u in users.values) {
            val obj = JSONObject().apply {
                put("employeeId", u.employeeId)
                put("name", u.name)
                put("email", u.email)
                put("password", u.password)
            }
            arr.put(obj)
        }
        prefs.edit().putString("registered_users_json", arr.toString()).apply()
    }

    fun register(name: String, employeeId: String, email: String, pass: String, confirmPass: String): Result<Unit> {
        val trimmedId = employeeId.trim()
        val trimmedName = name.trim()
        val trimmedEmail = email.trim()
        if (trimmedId.isEmpty() || trimmedName.isEmpty() || trimmedEmail.isEmpty() || pass.isEmpty()) {
            return Result.failure(IllegalArgumentException("All fields are required"))
        }
        if (pass != confirmPass) {
            return Result.failure(IllegalArgumentException("Passwords do not match"))
        }
        val users = getUsers()
        if (users.containsKey(trimmedId)) {
            return Result.failure(IllegalArgumentException("Employee ID already registered"))
        }
        val profile = UserProfile(trimmedId, trimmedName, trimmedEmail, pass)
        users[trimmedId] = profile
        saveUsers(users)

        // Auto login
        prefs.edit()
            .putBoolean("is_logged_in", true)
            .putString("current_emp_id", trimmedId)
            .putString("current_name", trimmedName)
            .putString("current_email", trimmedEmail)
            .apply()

        _currentUser.value = profile
        _isLoggedIn.value = true
        return Result.success(Unit)
    }

    fun login(employeeId: String, pass: String): Result<Unit> {
        val trimmedId = employeeId.trim()
        if (trimmedId.isEmpty() || pass.isEmpty()) {
            return Result.failure(IllegalArgumentException("Employee ID and password are required"))
        }
        val users = getUsers()
        val user = users[trimmedId] ?: return Result.failure(IllegalArgumentException("Employee ID not found. Please register."))
        if (user.password != pass) {
            return Result.failure(IllegalArgumentException("Incorrect password"))
        }

        prefs.edit()
            .putBoolean("is_logged_in", true)
            .putString("current_emp_id", user.employeeId)
            .putString("current_name", user.name)
            .putString("current_email", user.email)
            .apply()

        _currentUser.value = user
        _isLoggedIn.value = true
        return Result.success(Unit)
    }

    fun logout() {
        prefs.edit()
            .putBoolean("is_logged_in", false)
            .remove("current_emp_id")
            .remove("current_name")
            .remove("current_email")
            .apply()
        _isLoggedIn.value = false
        _currentUser.value = UserProfile("", "", "", "")
    }
}
