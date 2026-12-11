import React from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Check, EyeOff, Flag, Loader2, RotateCw, ShieldCheck, X } from "lucide-react";
import toast from "react-hot-toast";

import {
  getAdminReviewReports,
  getAdminReviews,
  moderateMovieReview,
  resolveMovieReviewReport,
} from "../../lib/reviews";

const QUEUE_STATUSES = ["PENDING", "HIDDEN", "PUBLISHED", "REJECTED"];

function PageControls({ page, totalPages, setPage }) {
  if (totalPages <= 1) return null;
  return (
    <div className="flex items-center justify-between border-t border-white/[.08] px-4 py-3 text-xs text-white/45">
      <button
        type="button"
        disabled={page <= 0}
        onClick={() => setPage((value) => Math.max(0, value - 1))}
        className="rounded-lg border border-white/10 px-3 py-2 disabled:opacity-30"
      >
        Previous
      </button>
      <span>Page {page + 1} of {totalPages}</span>
      <button
        type="button"
        disabled={page + 1 >= totalPages}
        onClick={() => setPage((value) => value + 1)}
        className="rounded-lg border border-white/10 px-3 py-2 disabled:opacity-30"
      >
        Next
      </button>
    </div>
  );
}

export default function AdminMovieReviews() {
  const queryClient = useQueryClient();
  const [status, setStatus] = React.useState("PENDING");
  const [page, setPage] = React.useState(0);
  const [showReports, setShowReports] = React.useState(false);
  const [reportPage, setReportPage] = React.useState(0);

  const queueQuery = useQuery({
    queryKey: ["admin", "reviews", status, page],
    queryFn: () => getAdminReviews(status, page),
    enabled: !showReports,
  });
  const reportsQuery = useQuery({
    queryKey: ["admin", "review-reports", reportPage],
    queryFn: () => getAdminReviewReports("OPEN", reportPage),
    enabled: showReports,
  });

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ["admin", "reviews"] });
    queryClient.invalidateQueries({ queryKey: ["admin", "review-reports"] });
  };
  const moderationMutation = useMutation({
    mutationFn: ({ reviewId, nextStatus }) =>
      moderateMovieReview(reviewId, { status: nextStatus }),
    onSuccess: () => {
      toast.success("Review moderation updated.");
      refresh();
    },
    onError: (error) => toast.error(error.message || "Could not update review."),
  });
  const reportMutation = useMutation({
    mutationFn: ({ reportId, nextStatus }) =>
      resolveMovieReviewReport(reportId, nextStatus),
    onSuccess: () => {
      toast.success("Report resolved.");
      refresh();
    },
    onError: (error) => toast.error(error.message || "Could not resolve report."),
  });

  const pageData = queueQuery.data;
  const reportData = reportsQuery.data;

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="flex items-center gap-2 text-xs font-semibold uppercase tracking-[.2em] text-cyan-300">
            <ShieldCheck size={15} /> Audience safety
          </p>
          <h1 className="mt-2 text-2xl font-semibold">Review moderation</h1>
          <p className="mt-1 text-sm text-white/45">Publish, hide, or reject audience reviews and resolve reports.</p>
        </div>
        <button
          type="button"
          onClick={() => {
            setShowReports((value) => !value);
            setPage(0);
            setReportPage(0);
          }}
          className="rounded-xl border border-white/10 px-4 py-2.5 text-sm text-white/65 hover:border-cyan-300/30 hover:text-cyan-100"
        >
          {showReports ? "Review queue" : "Open reports"}
        </button>
      </header>

      {showReports ? (
        <section className="overflow-hidden rounded-2xl border border-white/[.08] bg-white/[.02]">
          <div className="flex items-center justify-between border-b border-white/[.08] px-4 py-4">
            <h2 className="flex items-center gap-2 font-semibold"><Flag size={16} /> Open reports</h2>
            <button type="button" onClick={() => reportsQuery.refetch()} className="text-xs text-cyan-200">
              <RotateCw size={14} className="inline mr-1" />Refresh
            </button>
          </div>
          {reportsQuery.isLoading ? (
            <div className="flex items-center gap-2 p-8 text-sm text-white/45"><Loader2 size={16} className="animate-spin" />Loading reports...</div>
          ) : reportsQuery.isError ? (
            <p role="alert" className="p-5 text-sm text-rose-200">{reportsQuery.error.message || "Could not load reports."}</p>
          ) : reportData?.reports?.length ? (
            <>
              <div className="divide-y divide-white/[.06]">
                {reportData.reports.map((report) => (
                  <article key={report.id} className="space-y-3 p-4 sm:p-5">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <p className="text-sm font-medium text-white">{report.reason.replaceAll("_", " ")} · {report.reporterName}</p>
                      <span className="text-xs text-white/35">Review #{report.reviewId} · Movie #{report.movieId}</span>
                    </div>
                    {report.reviewText && <p className="whitespace-pre-wrap text-sm text-white/65">{report.reviewText}</p>}
                    {report.details && <p className="text-xs text-white/45">Report details: {report.details}</p>}
                    <div className="flex flex-wrap gap-2">
                      <button
                        type="button"
                        disabled={reportMutation.isPending}
                        onClick={() => reportMutation.mutate({ reportId: report.id, nextStatus: "REVIEWED" })}
                        className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-300/10 px-3 py-2 text-xs text-emerald-100 disabled:opacity-40"
                      >
                        <Check size={14} /> Reviewed
                      </button>
                      <button
                        type="button"
                        disabled={reportMutation.isPending}
                        onClick={() => reportMutation.mutate({ reportId: report.id, nextStatus: "DISMISSED" })}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-white/10 px-3 py-2 text-xs text-white/55 disabled:opacity-40"
                      >
                        <X size={14} /> Dismiss
                      </button>
                    </div>
                  </article>
                ))}
              </div>
              <PageControls page={reportData.page} totalPages={reportData.totalPages} setPage={setReportPage} />
            </>
          ) : (
            <p className="p-8 text-center text-sm text-white/40">No open reports.</p>
          )}
        </section>
      ) : (
        <section className="overflow-hidden rounded-2xl border border-white/[.08] bg-white/[.02]">
          <div className="flex flex-wrap gap-2 border-b border-white/[.08] p-4">
            {QUEUE_STATUSES.map((item) => (
              <button
                key={item}
                type="button"
                onClick={() => {
                  setStatus(item);
                  setPage(0);
                }}
                aria-pressed={status === item}
                className={`rounded-full px-3 py-1.5 text-xs ${
                  status === item ? "bg-cyan-300/15 text-cyan-100" : "border border-white/10 text-white/45"
                }`}
              >
                {item.replaceAll("_", " ")}
              </button>
            ))}
          </div>
          {queueQuery.isLoading ? (
            <div className="flex items-center gap-2 p-8 text-sm text-white/45"><Loader2 size={16} className="animate-spin" />Loading reviews...</div>
          ) : queueQuery.isError ? (
            <p role="alert" className="p-5 text-sm text-rose-200">{queueQuery.error.message || "Could not load reviews."}</p>
          ) : pageData?.reviews?.length ? (
            <>
              <div className="divide-y divide-white/[.06]">
                {pageData.reviews.map((review) => (
                  <article key={review.id} className="space-y-3 p-4 sm:p-5">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <p className="font-medium text-white">{review.authorName} · {review.overallRating}/5</p>
                      <span className="text-xs text-white/35">Movie #{review.movieId} · {review.verifiedAttendance ? "Verified attendance" : "General audience"}</span>
                    </div>
                    {review.reviewText ? (
                      <p className="whitespace-pre-wrap text-sm leading-6 text-white/65">{review.reviewText}</p>
                    ) : (
                      <p className="text-sm italic text-white/35">Rating only</p>
                    )}
                    {review.spoiler && <p className="text-xs text-amber-200">Marked as containing spoilers</p>}
                    <div className="flex flex-wrap items-center gap-2">
                      {review.status !== "PUBLISHED" && (
                        <button
                          type="button"
                          disabled={moderationMutation.isPending}
                          onClick={() => moderationMutation.mutate({ reviewId: review.id, nextStatus: "PUBLISHED" })}
                          className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-300/10 px-3 py-2 text-xs text-emerald-100 disabled:opacity-40"
                        >
                          <Check size={14} /> Publish
                        </button>
                      )}
                      {review.status !== "HIDDEN" && review.status !== "REMOVED" && (
                        <button
                          type="button"
                          disabled={moderationMutation.isPending}
                          onClick={() => moderationMutation.mutate({ reviewId: review.id, nextStatus: "HIDDEN" })}
                          className="inline-flex items-center gap-1.5 rounded-lg border border-white/10 px-3 py-2 text-xs text-white/55 disabled:opacity-40"
                        >
                          <EyeOff size={14} /> Hide
                        </button>
                      )}
                      {review.status !== "REJECTED" && review.status !== "REMOVED" && (
                        <button
                          type="button"
                          disabled={moderationMutation.isPending}
                          onClick={() => moderationMutation.mutate({ reviewId: review.id, nextStatus: "REJECTED" })}
                          className="inline-flex items-center gap-1.5 rounded-lg border border-rose-300/15 px-3 py-2 text-xs text-rose-200 disabled:opacity-40"
                        >
                          <X size={14} /> Reject
                        </button>
                      )}
                    </div>
                  </article>
                ))}
              </div>
              <PageControls page={pageData.page} totalPages={pageData.totalPages} setPage={setPage} />
            </>
          ) : (
            <p className="p-8 text-center text-sm text-white/40">No reviews in this queue.</p>
          )}
        </section>
      )}
    </div>
  );
}
