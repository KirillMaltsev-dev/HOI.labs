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
