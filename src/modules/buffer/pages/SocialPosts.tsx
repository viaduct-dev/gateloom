import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { executeGraphQL } from "@/lib/graphql";

const GET_BUFFER_PROFILES = `
  query GetBufferProfiles {
    bufferProfiles {
      id
      service
      formattedUsername
    }
  }
`;

const GET_BUFFER_PENDING_POSTS = `
  query GetBufferPendingPosts($profileId: String!) {
    bufferPendingPosts(profileId: $profileId) {
      id
      text
      status
      scheduledAt
      profileId
    }
  }
`;

const GET_BUFFER_SENT_POSTS = `
  query GetBufferSentPosts($profileId: String!) {
    bufferSentPosts(profileId: $profileId) {
      id
      text
      status
      createdAt
      profileId
    }
  }
`;

interface BufferProfile {
  id: string;
  service: string;
  formattedUsername: string;
}

interface BufferPost {
  id: string;
  text: string;
  status: string;
  scheduledAt?: string;
  createdAt?: string;
  profileId: string;
}

function formatDate(iso?: string) {
  if (!iso) return null;
  return new Date(iso).toLocaleString(undefined, {
    month: "short",
    day: "numeric",
    hour: "numeric",
    minute: "2-digit",
  });
}

function serviceIcon(service: string) {
  const icons: Record<string, string> = {
    twitter: "𝕏",
    linkedin: "in",
    instagram: "📷",
    facebook: "f",
    mastodon: "🐘",
  };
  return icons[service.toLowerCase()] ?? service[0].toUpperCase();
}

export default function SocialPosts() {
  const [selectedProfileId, setSelectedProfileId] = useState<string | null>(null);
  const [tab, setTab] = useState<"pending" | "sent">("pending");

  const { data: profilesData, isLoading: profilesLoading } = useQuery({
    queryKey: ["bufferProfiles"],
    queryFn: () => executeGraphQL<{ bufferProfiles: BufferProfile[] }>(GET_BUFFER_PROFILES),
  });

  const profiles = profilesData?.data?.bufferProfiles ?? [];
  const activeProfileId = selectedProfileId ?? profiles[0]?.id ?? null;

  const { data: pendingData, isLoading: pendingLoading } = useQuery({
    queryKey: ["bufferPendingPosts", activeProfileId],
    queryFn: () =>
      executeGraphQL<{ bufferPendingPosts: BufferPost[] }>(GET_BUFFER_PENDING_POSTS, {
        profileId: activeProfileId,
      }),
    enabled: !!activeProfileId && tab === "pending",
  });

  const { data: sentData, isLoading: sentLoading } = useQuery({
    queryKey: ["bufferSentPosts", activeProfileId],
    queryFn: () =>
      executeGraphQL<{ bufferSentPosts: BufferPost[] }>(GET_BUFFER_SENT_POSTS, {
        profileId: activeProfileId,
      }),
    enabled: !!activeProfileId && tab === "sent",
  });

  const posts =
    tab === "pending"
      ? (pendingData?.data?.bufferPendingPosts ?? [])
      : (sentData?.data?.bufferSentPosts ?? []);

  const postsLoading = tab === "pending" ? pendingLoading : sentLoading;

  return (
    <div className="space-y-8">
      {/* Header */}
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <div className="flex items-start justify-between">
          <div>
            <h2 className="text-3xl font-bold">Social Posts</h2>
            <p className="mt-2 text-slate-400">Schedule and publish posts via Buffer.</p>
          </div>
          <a
            href="https://buffer.com"
            target="_blank"
            rel="noopener noreferrer"
            className="rounded-2xl bg-blue-600 px-5 py-3 font-medium text-white transition hover:bg-blue-500"
          >
            Open Buffer
          </a>
        </div>
      </div>

      {profilesLoading ? (
        <div className="text-slate-400">Loading profiles...</div>
      ) : profiles.length === 0 ? (
        <div className="rounded-2xl border border-dashed border-slate-700 bg-slate-950/50 p-12 text-center">
          <p className="text-lg font-semibold text-slate-300">No Buffer profiles found</p>
          <p className="mt-2 text-sm text-slate-500">
            Make sure <code className="text-slate-400">BUFFER_ACCESS_TOKEN</code> is set in the
            backend environment and has at least one connected social profile.
          </p>
        </div>
      ) : (
        <>
          {/* Profile tabs */}
          <div className="flex gap-2 flex-wrap">
            {profiles.map((profile) => (
              <button
                key={profile.id}
                onClick={() => setSelectedProfileId(profile.id)}
                className={`flex items-center gap-2 rounded-xl px-4 py-2 text-sm font-medium transition ${
                  activeProfileId === profile.id
                    ? "bg-blue-600 text-white"
                    : "bg-slate-800 text-slate-300 hover:bg-slate-700"
                }`}
              >
                <span className="inline-flex h-6 w-6 items-center justify-center rounded-full bg-slate-700 text-xs font-bold">
                  {serviceIcon(profile.service)}
                </span>
                {profile.formattedUsername}
              </button>
            ))}
          </div>

          {/* Pending / Sent tabs */}
          <div className="flex gap-1 rounded-xl bg-slate-900 p-1 w-fit">
            {(["pending", "sent"] as const).map((t) => (
              <button
                key={t}
                onClick={() => setTab(t)}
                className={`rounded-lg px-4 py-1.5 text-sm font-medium capitalize transition ${
                  tab === t ? "bg-slate-700 text-white" : "text-slate-400 hover:text-slate-200"
                }`}
              >
                {t}
              </button>
            ))}
          </div>

          {/* Posts list */}
          {postsLoading ? (
            <div className="text-slate-400">Loading posts...</div>
          ) : posts.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-slate-700 bg-slate-950/50 p-10 text-center">
              <p className="text-slate-400">No {tab} posts.</p>
            </div>
          ) : (
            <div className="space-y-3">
              {posts.map((post) => (
                <div
                  key={post.id}
                  className="rounded-2xl border border-slate-800 bg-slate-900/60 p-5"
                >
                  <p className="text-slate-100 leading-relaxed">{post.text}</p>
                  <div className="mt-3 flex items-center gap-4 text-xs text-slate-500">
                    <span className="capitalize rounded-full bg-slate-800 px-2 py-0.5">
                      {post.status}
                    </span>
                    {post.scheduledAt && (
                      <span>Scheduled: {formatDate(post.scheduledAt)}</span>
                    )}
                    {post.createdAt && (
                      <span>Created: {formatDate(post.createdAt)}</span>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  );
}
