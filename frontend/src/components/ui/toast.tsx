"use client";

import { Toast } from "@base-ui/react/toast";

const manager = Toast.createToastManager();

/** Confirma algo que acabou de ser feito. Some sozinho: erros devem ficar na tela. */
export function notify(message: string) {
  manager.add({ title: message });
}

export function Toaster() {
  return (
    <Toast.Provider toastManager={manager} limit={1}>
      <Toast.Portal>
        <Toast.Viewport className="pointer-events-none fixed inset-x-3 bottom-25 z-60 grid justify-items-center md:bottom-10">
          <ToastList />
        </Toast.Viewport>
      </Toast.Portal>
    </Toast.Provider>
  );
}

function ToastList() {
  const { toasts } = Toast.useToastManager();
  return toasts.map((toast) => (
    <Toast.Root
      key={toast.id}
      toast={toast}
      className="pointer-events-auto col-start-1 row-start-1 rounded-[20px] bg-(--navigation) px-6 py-3.25 text-white shadow-lg transition-opacity duration-200 data-ending-style:opacity-0 data-limited:opacity-0 data-starting-style:opacity-0 md:rounded-full"
    >
      <Toast.Title render={<p />} />
    </Toast.Root>
  ));
}
