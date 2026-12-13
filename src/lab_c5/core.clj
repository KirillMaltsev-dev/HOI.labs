(ns lab-c5.core
  (:import [java.util.concurrent CyclicBarrier TimeUnit]))

(defn- transact [metrics operation]
  (swap! metrics update :transactions inc)
  (dosync
    (swap! metrics update :transaction-starts inc)
    (operation)))

(defn- reserve-forks! [metrics forks]
  (transact metrics
            (fn []
              (when-not (some #(:taken? @%) forks)
                (doseq [fork forks]
                  (alter fork assoc :taken? true))
                true))))

(defn- release-forks! [metrics forks used?]
  (transact metrics
            (fn []
              (doseq [fork forks]
                (alter fork (fn [state]
                              (cond-> (assoc state :taken? false)
                                used? (update :uses inc))))))))

(defn- wait-for-forks! [metrics forks]
  (loop []
    (when-not (reserve-forks! metrics forks)
      (Thread/sleep 1)
      (recur))))

(defn- run-table [philosopher-count work]
  (let [forks (vec (repeatedly philosopher-count #(ref {:taken? false :uses 0})))
        metrics (atom {:transactions 0 :transaction-starts 0})
        started (System/nanoTime)
        workers (mapv (fn [index]
                        (let [left (forks index)
                              right (forks (mod (inc index) philosopher-count))]
                          (future (work metrics left right))))
                      (range philosopher-count))
        meals (mapv deref workers)
        elapsed-ms (/ (- (System/nanoTime) started) 1e6)
        {:keys [transactions transaction-starts]} @metrics]
    {:philosophers philosopher-count
     :meals-by-philosopher meals
     :fork-uses (mapv (comp :uses deref) forks)
     :elapsed-ms elapsed-ms
     :transactions transactions
     :transaction-starts transaction-starts
     :transaction-restarts (- transaction-starts transactions)}))

(defn- validate-counts [philosophers cycles]
  (when-not (and (integer? philosophers) (<= 2 philosophers)
                 (integer? cycles) (<= 0 cycles))
    (throw (IllegalArgumentException.
            "Expected at least two philosophers and a non-negative cycle count"))))

(defn simulate [philosophers thinking-ms dining-ms meals]
  (validate-counts philosophers meals)
  (when-not (every? #(and (integer? %) (<= 0 %)) [thinking-ms dining-ms])
    (throw (IllegalArgumentException. "Periods must be non-negative milliseconds")))
  (run-table philosophers
             (fn [metrics left right]
               (let [forks [left right]]
                 (dotimes [_ meals]
                   (Thread/sleep (long thinking-ms))
                   (wait-for-forks! metrics forks)
                   (try
                     (Thread/sleep (long dining-ms))
                     (finally
                       (release-forks! metrics forks true))))
                 meals))))

(defn livelock-demo [philosophers rounds]
  (validate-counts philosophers rounds)
  (let [barrier (CyclicBarrier. philosophers)]
    (assoc (run-table philosophers
                      (fn [metrics left right]
                        (loop [round 0, meals 0]
                          (if (= round rounds)
                            meals
                            (do
                              (reserve-forks! metrics [left])
                              ;; Everyone holds their left fork before anyone tries the right one
                              (.await barrier 10 TimeUnit/SECONDS)
                              (let [right-taken? (reserve-forks! metrics [right])
                                    used-forks (if right-taken? [left right] [left])]
                                (.await barrier 10 TimeUnit/SECONDS)
                                (release-forks! metrics used-forks right-taken?)
                                (recur (inc round) (if right-taken? (inc meals) meals))))))))
           :rounds rounds)))

(defn- parse-args [args expected]
  (let [numbers (mapv parse-long args)]
    (when (or (not= expected (count numbers)) (some nil? numbers))
      (throw (IllegalArgumentException.
              "Usage: philosophers thinking-ms dining-ms meals | --livelock philosophers rounds")))
    numbers))

(defn -main [& args]
  (try
    (cond
      (empty? args) (doseq [philosophers [4 5]]
                      (prn (simulate philosophers 1 1 20)))
      (= "--livelock" (first args)) (prn (apply livelock-demo (parse-args (rest args) 2)))
      :else (prn (apply simulate (parse-args args 4))))
    (finally
      (shutdown-agents))))
