"use client";
import { ReactFlow, Background, Controls, Handle, Position } from "reactflow";
import "reactflow/dist/style.css";

const NODE_COLORS: Record<string, string> = {
  PAPER: "#2563eb",
  TOPIC: "#7c3aed",
  METHOD: "#16a34a",
  TASK: "#ea580c",
  DATASET: "#db2777",
};

export type GraphNode = {
  id: number;
  label: string;
  nodeType?: string;
  paperId?: number;
};

export type GraphEdge = {
  id: number;
  source: number;
  target: number;
  edgeType: string;
  weight: number;
};

function nodeStyle(nodeType: string | undefined): React.CSSProperties {
  const color = NODE_COLORS[nodeType ?? "PAPER"] ?? NODE_COLORS.PAPER;
  return {
    background: color,
    color: "#ffffff",
    padding: "6px 10px",
    borderRadius: 6,
    fontSize: 12,
    border: "1px solid rgba(0,0,0,0.2)",
    maxWidth: 200,
    textAlign: "center" as const,
    wordBreak: "break-word" as const,
  };
}

function FlowNode({ data }: { data: { label: string; nodeType: string } }) {
  return (
    <div style={nodeStyle(data.nodeType)}>
      <Handle type="target" position={Position.Top} style={{ background: "#555" }} />
      {data.label}
      <Handle type="source" position={Position.Bottom} style={{ background: "#555" }} />
    </div>
  );
}

const nodeTypes = { paperNode: FlowNode };

export function PaperGraphView({
  nodes,
  edges,
  onNodeClick,
}: {
  nodes: GraphNode[];
  edges: GraphEdge[];
  onNodeClick: (nodeId: number, nodeType?: string) => void;
}) {
  const flowNodes = nodes.map((n) => ({
    id: String(n.id),
    type: "paperNode",
    data: { label: n.label, nodeType: n.nodeType ?? "PAPER" },
    position: { x: 0, y: 0 },
  }));
  const flowEdges = edges.map((e) => ({
    id: String(e.id),
    source: String(e.source),
    target: String(e.target),
    label: e.edgeType,
    animated: false,
  }));
  return (
    <div
      data-testid="paper-graph-view"
      style={{ height: 600, width: "100%" }}
    >
      <ReactFlow
        nodes={flowNodes}
        edges={flowEdges}
        nodeTypes={nodeTypes}
        onNodeClick={(_, node) => onNodeClick(Number(node.id), (node.data as { nodeType?: string }).nodeType)}
        fitView
      >
        <Background />
        <Controls />
      </ReactFlow>
    </div>
  );
}

export function nodeColorFor(nodeType: string | undefined): string {
  return NODE_COLORS[nodeType ?? "PAPER"] ?? NODE_COLORS.PAPER;
}