package com.example.sync;

import com.pulumi.core.Output;
import com.pulumi.core.TypeShape;
import com.pulumi.core.annotations.Import;
import com.pulumi.core.annotations.CustomType;
import com.pulumi.deployment.Deployment;
import com.pulumi.deployment.InvokeOptions;
import com.pulumi.resources.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Minimal bindings for the parameterized Google Workspace provider schema (0.7.0).
 * The registry's Java examples require locally generated bindings; no Maven SDK is published.
 * All Google operations here run through Pulumi's Terraform provider bridge.
 */
public final class GoogleWorkspacePulumi {
    private GoogleWorkspacePulumi() {}

    public static CompletableFuture<String> registerPackage() {
        // Value copied from the provider's public schema parameterization.
        return Deployment.getInstance().registerPackage("terraform-provider", "0.8.0", "",
            "googleworkspace", "0.7.0",
            "eyJyZW1vdGUiOnsidXJsIjoicmVnaXN0cnkub3BlbnRvZnUub3JnL2hhc2hpY29ycC9nb29nbGV3b3Jrc3BhY2UiLCJ2ZXJzaW9uIjoiMC43LjAifX0=");
    }

    public static final class ProviderArgs extends ResourceArgs {
        @Import(name="credentials", required=true) private Output<String> credentials;
        @Import(name="customerId", required=true) private Output<String> customerId;
        @Import(name="impersonatedUserEmail", required=true) private Output<String> impersonatedUserEmail;
        @Import(name="oauthScopes", required=true) private Output<List<String>> oauthScopes;
        public ProviderArgs(String credentials, String customerId, String adminEmail) {
            this.credentials = Output.ofSecret(credentials);
            this.customerId = Output.of(customerId);
            this.impersonatedUserEmail = Output.of(adminEmail);
            this.oauthScopes = Output.of(List.of(
                "https://www.googleapis.com/auth/admin.directory.group.readonly",
                "https://www.googleapis.com/auth/admin.directory.group.member"));
        }
    }

    public static final class Provider extends ProviderResource {
        public Provider(ProviderArgs args, CompletableFuture<String> packageRef) {
            super("googleworkspace", "google-workspace", args, CustomResourceOptions.Empty, false, packageRef);
        }
    }

    public static final class MemberArgs extends ResourceArgs {
        @Import(name="groupId", required=true) private Output<String> groupId;
        @Import(name="email", required=true) private Output<String> email;
        @Import(name="role", required=true) private Output<String> role;
        public MemberArgs(String groupId, String email) {
            this.groupId = Output.of(groupId);
            this.email = Output.of(email);
            this.role = Output.of("MEMBER");
        }
    }

    public static final class Member extends CustomResource {
        public Member(String name, String groupId, String email, Provider provider, CompletableFuture<String> packageRef) {
            super("googleworkspace:index/groupMember:GroupMember", name,
                new MemberArgs(groupId, email), CustomResourceOptions.builder().provider(provider).build(),
                false, packageRef);
        }
    }

    public static final class GroupLookupArgs extends InvokeArgs {
        @Import(name="email") private String email;
        public GroupLookupArgs(String email) { this.email = email; }
    }
    public static final class MembersLookupArgs extends InvokeArgs {
        @Import(name="groupId", required=true) private String groupId;
        @Import(name="includeDerivedMembership") private Boolean includeDerivedMembership = false;
        public MembersLookupArgs(String groupId) { this.groupId = groupId; }
    }

    public static CompletableFuture<Group> getGroup(String email, Provider provider, CompletableFuture<String> packageRef) {
        return Deployment.getInstance().invokeAsync("googleworkspace:index/getGroup:getGroup", TypeShape.of(Group.class),
            new GroupLookupArgs(email), InvokeOptions.builder().provider(provider).build(), packageRef);
    }
    public static CompletableFuture<Members> getMembers(String groupId, Provider provider, CompletableFuture<String> packageRef) {
        return Deployment.getInstance().invokeAsync("googleworkspace:index/getGroupMembers:getGroupMembers", TypeShape.of(Members.class),
            new MembersLookupArgs(groupId), InvokeOptions.builder().provider(provider).build(), packageRef);
    }

    @CustomType
    public static final class Group {
        private String id = null;
        public String id() { return id; }
        private String email = null;
        public String email() { return email; }
        private String name = null;
        public String name() { return name; }
        public static Builder builder() { return new Builder(); }
        @CustomType.Builder
        public static final class Builder {
            private final Group value = new Group();
            @CustomType.Setter
            public Builder id(String id) { value.id = id; return this; }
            @CustomType.Setter
            public Builder email(String email) { value.email = email; return this; }
            @CustomType.Setter
            public Builder name(String name) { value.name = name; return this; }
            public Group build() { return value; }
        }
    }

    @CustomType
    public static final class GroupMember {
        private String id = null;
        public String id() { return id; }
        private String email = null;
        public String email() { return email; }
        private String role = null;
        public String role() { return role; }
        private String type = null;
        public String type() { return type; }
        public static Builder builder() { return new Builder(); }
        @CustomType.Builder
        public static final class Builder {
            private final GroupMember value = new GroupMember();
            @CustomType.Setter
            public Builder id(String id) { value.id = id; return this; }
            @CustomType.Setter
            public Builder email(String email) { value.email = email; return this; }
            @CustomType.Setter
            public Builder role(String role) { value.role = role; return this; }
            @CustomType.Setter
            public Builder type(String type) { value.type = type; return this; }
            public GroupMember build() { return value; }
        }
    }

    @CustomType
    public static final class Members {
        private List<GroupMember> members = List.of();
        public List<GroupMember> members() { return members; }
        public static Builder builder() { return new Builder(); }
        @CustomType.Builder
        public static final class Builder {
            private final Members value = new Members();
            @CustomType.Setter
            public Builder members(List<GroupMember> members) { value.members = members; return this; }
            public Members build() { return value; }
        }
    }
}
