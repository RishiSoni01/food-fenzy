import { useEffect, useRef, useState, useId } from "react";
import { ApiError } from "./api";
import { useAction, ErrorBox } from "./App";

export function useCartChange() {
  const action = useAction();
  const [pending, setPending] = useState<{
    id: number;
    name: string;
    change: (replacement?: number) => Promise<unknown>;
  }>();
  async function run(
    change: (replacement?: number) => Promise<unknown>,
    replacement?: number,
  ) {
    return action.run(async () => {
      try {
        await change(replacement);
        setPending(undefined);
      } catch (e) {
        if (
          e instanceof ApiError &&
          e.code === "CART_RESTAURANT_CONFLICT" &&
          e.restaurantId
        ) {
          setPending({
            id: e.restaurantId,
            name: e.restaurantName || "another restaurant",
            change,
          });
          return;
        }
        throw e;
      }
    });
  }
  return {
    ...action,
    run,
    pending,
    cancel: () => setPending(undefined),
    confirm: () => pending && run(pending.change, pending.id),
  };
}
export function CartSwitchDialog({
  action,
}: {
  action: ReturnType<typeof useCartChange>;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useEffect(() => {
    if (action.pending) ref.current?.showModal();
    else ref.current?.close();
  }, [action.pending]);
  return (
    <dialog
      ref={ref}
      className="cart-dialog"
      aria-labelledby={titleId}
      onCancel={(e) => {
        e.preventDefault();
        if (!action.busy) action.cancel();
      }}
    >
      <span className="eyebrow">ONE KITCHEN, ONE BAG</span>
      <h2 id={titleId}>Start a new bag?</h2>
      <p>
        Your bag contains food from <strong>{action.pending?.name}</strong>.
        Starting a new bag will remove those items and add your new selection.
      </p>
      <ErrorBox error={action.error} />
      <div className="actions">
        <button
          className="secondary"
          disabled={action.busy}
          onClick={action.cancel}
          autoFocus
        >
          Keep current bag
        </button>
        <button
          className="button"
          disabled={action.busy}
          onClick={action.confirm}
        >
          Start new bag
        </button>
      </div>
    </dialog>
  );
}
