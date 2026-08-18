import type { ParsedTable } from "@/types";

export function TableCitationPopover({ table }: { table: ParsedTable }) {
  if (!table.rows || table.rows.length === 0) {
    return <div className="text-sm">{table.caption || "(empty table)"}</div>;
  }
  return (
    <div className="max-w-md">
      {table.caption ? <div className="text-sm font-medium mb-2">{table.caption}</div> : null}
      <table className="text-xs border-collapse w-full">
        <thead>
          <tr>
            {table.rows[0].map((h, i) => (
              <th key={`h-${i}`} className="border px-1">
                {h}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {table.rows.slice(1).map((row, rowIdx) => (
            <tr key={`r-${rowIdx}`}>
              {row.map((cell, cellIdx) => (
                <td key={`c-${rowIdx}-${cellIdx}`} className="border px-1">
                  {cell}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
