package com.example.services

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CheckboxGroupEntity(
    // After the encode_node_ids migration, the groups table PK is _uuid_id (UUID).
    // The `id` column is a GENERATED TEXT column containing the encoded GlobalID.
    // We map _uuid_id → id here so all call sites that pass id to globalIDFor()
    // or use it as a UUID filter key continue to receive the raw UUID.
    @SerialName("_uuid_id") val id: String,
    val name: String,
    val description: String? = null,
    val created_by: String,
    val status: String = "ACTIVE",
    val created_at: String,
    val updated_at: String
)

@Serializable
data class GroupMemberEntity(
    @SerialName("_uuid_id") val id: String,
    val group_id: String,
    val person_id: String,
    val joined_at: String
)

@Serializable
data class CreateGroupInput(
    val name: String,
    val description: String? = null,
    val created_by: String
)

@Serializable
data class AddMemberInput(
    val group_id: String,
    val person_id: String
)
