export default function SocialPosts() {
  return (
    <div className="space-y-8">
      <div className="rounded-3xl border border-slate-800 bg-slate-900/60 p-8">
        <div className="flex items-start justify-between">
          <div>
            <h2 className="text-3xl font-bold">Social Posts</h2>
            <p className="mt-2 text-slate-400">
              Schedule and publish posts via Buffer.
            </p>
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

      <div className="rounded-2xl border border-dashed border-slate-700 bg-slate-950/50 p-12 text-center">
        <div className="mx-auto mb-4 flex h-14 w-14 items-center justify-center rounded-2xl bg-slate-800">
          <svg className="h-7 w-7 text-slate-400" viewBox="0 0 24 24" fill="currentColor">
            <path d="M12 2C6.477 2 2 6.477 2 12s4.477 10 10 10 10-4.477 10-10S17.523 2 12 2zm0 18a8 8 0 110-16 8 8 0 010 16zm-1-11v2H9l3 3 3-3h-2V9h-2z"/>
          </svg>
        </div>
        <p className="text-lg font-semibold text-slate-300">Buffer integration coming soon</p>
        <p className="mt-2 text-sm text-slate-500">
          Connect your Buffer account to schedule and publish social media posts directly from Gateloom.
        </p>
      </div>
    </div>
  );
}
