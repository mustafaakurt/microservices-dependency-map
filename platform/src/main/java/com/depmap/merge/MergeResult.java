package com.depmap.merge;

import java.util.List;

public record MergeResult(List<MergedEdge> edges, List<String> warnings) {
}
