package com.srh.cinepass.dto;

/**
 * A genre that exists in the active catalogue and how many active movies use
 * it. The count helps the preference picker show meaningful choices first.
 */
public record GenreOption(String name, long count) {
}
