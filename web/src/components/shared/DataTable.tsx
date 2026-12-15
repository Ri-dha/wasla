import type { Key, ReactNode } from "react";
import { cn } from "@/lib/utils";

export interface Column<Row> {
  /** Stable id for the column. */
  id: string;
  header: ReactNode;
  cell: (row: Row) => ReactNode;
  /** Numbers and money: tabular figures that do not wrap. */
  numeric?: boolean;
  /** The cell that names the row; rendered as a row header. */
  rowHeader?: boolean;
  className?: string;
}

/**
 * daisyUI `table` on a white card. The card scrolls sideways when the table is wider than the
 * screen, so the page itself never does.
 */
export function DataTable<Row>({
  columns,
  rows,
  rowKey,
  caption,
  empty,
  className,
}: {
  columns: Column<Row>[];
  rows: Row[];
  rowKey: (row: Row) => Key;
  /** Read by screen readers; not shown. */
  caption?: string;
  /** Shown instead of the table when there are no rows (an `EmptyState`, usually). */
  empty?: ReactNode;
  className?: string;
}) {
  if (rows.length === 0 && empty) return <>{empty}</>;
  return (
    <div className={cn("overflow-x-auto rounded-box border border-base-300 bg-base-100", className)}>
      <table className="table">
        {caption && <caption className="sr-only">{caption}</caption>}
        <thead>
          <tr>
            {columns.map((column) => (
              <th key={column.id} scope="col" className="font-semibold text-base-content/70">
                {column.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={rowKey(row)}>
              {columns.map((column) => {
                const classes = cn(column.numeric && "whitespace-nowrap tabular-nums", column.className);
                return column.rowHeader ? (
                  <th key={column.id} scope="row" className={cn("font-normal", classes)}>
                    {column.cell(row)}
                  </th>
                ) : (
                  <td key={column.id} className={classes}>
                    {column.cell(row)}
                  </td>
                );
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
