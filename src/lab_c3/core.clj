(ns lab-c3.core)

(defn parallel-filter
  "Lazily returns matching elements in input order using a bounded number of futures"
  ([pred coll]
   (parallel-filter pred coll 128 (.availableProcessors (Runtime/getRuntime))))
  ([pred coll block-size parallelism]
   (when-not (and (pos-int? block-size) (pos-int? parallelism))
     (throw (IllegalArgumentException. "Block size and parallelism must be positive integers")))
   (letfn [(step [pending blocks]
             (lazy-seq
               (loop [pending pending
                      blocks blocks]
                 (if-let [block (when (< (count pending) parallelism)
                                  (first blocks))]
                   (recur (conj pending (future (into [] (filter pred) block)))
                          (rest blocks))
                   (when-let [task (peek pending)]
                     (let [matches @task
                           pending (pop pending)]
                       (if (seq matches)
                         (concat matches (step pending blocks))
                         (recur pending blocks))))))))]
     (step clojure.lang.PersistentQueue/EMPTY (partition-all block-size coll)))))

(defn- prime? [^long n]
  (and (> n 1)
       (or (= n 2)
           (and (odd? n)
                (loop [divisor 3]
                  (cond
                    (> (* divisor divisor) n) true
                    (zero? (rem n divisor)) false
                    :else (recur (+ divisor 2))))))))

(defn -main [& _]
  (try
    (let [numbers (vec (range 1000000001 1000320001 2))
          sequential #(vec (filter prime? numbers))
          parallel #(vec (parallel-filter prime? numbers))]
      ;; Warm up the JVM and the future pool before measuring
      (sequential)
      (parallel)
      (println "Sequential filter")
      (let [sequential-result (time (sequential))]
        (println "Parallel filter")
        (let [parallel-result (time (parallel))]
          (when-not (= sequential-result parallel-result)
            (throw (IllegalStateException. "Filter results differ")))
          (println "Matching elements" (count parallel-result)))))
    (finally (shutdown-agents))))
