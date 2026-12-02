package com.example.server

import org.apache.ftpserver.ftplet.Authentication
import org.apache.ftpserver.ftplet.User
import org.apache.ftpserver.ftplet.UserManager
import org.apache.ftpserver.usermanager.impl.BaseUser

class InMemoryUserManager(
    @Volatile private var configuredUser: BaseUser
) : UserManager {

    fun updateUser(user: BaseUser) {
        configuredUser = user
    }

    override fun getUserByName(name: String?): User {
        // Passwordless: always return the configured storage user regardless of requested name
        return configuredUser
    }

    override fun getAllUserNames(): Array<String> {
        return arrayOf("anonymous")
    }

    override fun delete(name: String?) {
        // Not applicable for passwordless mode
    }

    override fun save(user: User?) {
        if (user is BaseUser) {
            configuredUser = user
        }
    }

    override fun doesExist(name: String?): Boolean {
        // Any user id or anonymous is accepted
        return true
    }

    override fun authenticate(authentication: Authentication?): User {
        // Passwordless: accept any authentication attempt (anonymous, blank, or any credentials)
        return configuredUser
    }

    override fun getAdminName(): String {
        return "anonymous"
    }

    override fun isAdmin(name: String?): Boolean {
        return true
    }
}
