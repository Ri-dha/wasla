import type { Key, KeyboardEvent, MouseEvent, ReactNode } from "react";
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
  /** This column's cell in the footer row (a total, usually). The row shows when any column has one. */
  footer?: ReactNode;
  className?: string;
}

/** A click on one of these inside a row belongs to that control, not to the row. */
const CONTROLS = "a, button, input, select, textarea, label, summary";

/**
 * daisyUI `table` on a white card. The card scrolls sideways when the table is wider than the
 * screen, so the page itself never does.
 *
 * With `onRowClick` a row can be picked with the pointer or, focused with Tab, with Enter or Space;
 * `selectedRowId` marks the picked row. Controls inside a row keep their own clicks.
 */
export function DataTable<Row>({
  columns,
  rows,
  rowKey,
  caption,
  empty,
  selectedRowId,
  onRowClick,
  className,
}: {
  columns: Column<Row>[];
  rows: Row[];
  rowKey: (row: Row) => Key;
  /** Read by screen readers; not shown. */
  caption?: string;
  /** Shown instead of the table when there are no rows (an `EmptyState`, usually). */
  empty?: ReactNode;
  /** The `rowKey` of the row to show as picked. */
  selectedRowId?: Key | null;
  /** Makes rows pickable. */
  onRowClick?: (row: Row) => void;
  className?: string;
}) {
  if (rows.length === 0 && empty) return <>{empty}</>;
  const hasFooter = columns.some((column) => column.footer !== undefined);
  const rowProps = (row: Row, selected: boolean) =>
    onRowClick
      ? {
          tabIndex: 0,
          "aria-current": selected ? ("true" as const) : undefined,
          onClick: (event: MouseEvent<HTMLTableRowElement>) => {
            if (!(event.target as HTMLElement).closest(CONTROLS)) onRowClick(row);
          },
          onKeyDown: (event: KeyboardEvent<HTMLTableRowElement>) => {
            // Only when the row itself has focus: keys pressed on a button inside it are that button's.
            if (event.target !== event.currentTarget || (event.key !== "Enter" && event.key !== " ")) return;
            event.preventDefault();
            onRowClick(row);
          },
        }
      : {};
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
          {rows.map((row) => {
            const key = rowKey(row);
            const selected = selectedRowId != null && key === selectedRowId;
            return (
              <tr
                key={key}
                {...rowProps(row, selected)}
                className={cn(
                  onRowClick && "cursor-pointer hover:bg-base-200/50 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-primary",
                  selected && "bg-primary/5",
                )}
              >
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
            );
          })}
        </tbody>
        {hasFooter && (
          <tfoot>
            <tr>
              {columns.map((column) =>
                column.rowHeader ? (
                  <th key={column.id} scope="row" className="text-sm font-semibold text-base-content">
                    {column.footer}
                  </th>
                ) : (
                  <td key={column.id} className={cn("text-sm font-semibold text-base-content", column.numeric && "whitespace-nowrap tabular-nums")}>
                    {column.footer}
                  </td>
                ),
              )}
            </tr>
          </tfoot>
        )}
      </table>
    </div>
  );
}
