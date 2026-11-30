(ns task-c4-test
  (:require [clojure.test :refer [deftest is run-tests]]
            [task-c4 :refer [factory notify-msg storage supply-msg]]))

(defn- await-workers [& machines]
  (is (apply await-for 5000 (map :worker machines))))

(defn- supply! [store amount]
  (send (:worker store) supply-msg amount)
  (await-workers store))

(defn- stock [store]
  @(:storage store))

(defn- buffer [producer]
  (:buffer @(:worker producer)))

(deftest accumulates-inputs-and-clears-the-buffer-after-production
  (let [clocks (storage "Cuckoo-clock" 0)
        maker (factory 1 0 clocks "Lumber" 5 "Gears" 10)
        lumber (storage "Lumber" 0 maker)
        gears (storage "Gears" 0 maker)]
    (supply! lumber 2)
    (supply! gears 12)
    (await-workers maker)
    (await-workers clocks)
    (is (= {"Lumber" 2 "Gears" 10} (buffer maker)))
    (is (= 0 (stock clocks)))
    (is (= 0 (stock lumber)))
    (is (= 2 (stock gears)))

    (supply! lumber 3)
    (await-workers maker)
    (await-workers clocks)
    (is (= 1 (stock clocks)))
    (is (= {"Lumber" 0 "Gears" 0} (buffer maker)))

    (supply! lumber 10)
    (await-workers maker)
    (await-workers clocks)
    (is (= 1 (stock clocks)))
    (is (= 5 (stock lumber)))
    (is (= {"Lumber" 5 "Gears" 0} (buffer maker)))))

(deftest shares-an-insufficient-supply-between-factories
  (let [outputs [(storage "First" 0) (storage "Second" 0)]
        [first-maker second-maker] (mapv #(factory 1 0 % "Ore" 3) outputs)
        ore (storage "Ore" 0 first-maker second-maker)]
    (supply! ore 4)
    (await-workers first-maker second-maker)
    (apply await-workers outputs)
    (is (= [0 1] (sort (map stock outputs))))
    (is (= [0 1] (sort (map #(get (buffer %) "Ore") [first-maker second-maker]))))
    (is (= 0 (stock ore)))

    (supply! ore 5)
    (await-workers first-maker second-maker)
    (apply await-workers outputs)
    (is (= [1 2] (sort (map stock outputs))))
    (is (= 0 (stock ore)))
    (is (= {"Ore" 0} (buffer first-maker) (buffer second-maker)))))

(deftest a-rejected-withdrawal-keeps-the-factory-available
  (let [output (storage "Metal" 0)
        maker (factory 1 0 output "Ore" 1)
        ore (atom 1 :validator pos?)]
    (send (:worker maker) notify-msg "Ore" ore 1)
    (await-workers maker)
    (is (nil? (agent-error (:worker maker))))
    (is (= 1 @ore))
    (is (= {"Ore" 0} (buffer maker)))

    (swap! ore inc)
    (send (:worker maker) notify-msg "Ore" ore 1)
    (await-workers maker)
    (await-workers output)
    (is (= 1 @ore (stock output)))))

(defn -main [& _]
  (let [{:keys [fail error]} (try
                              (run-tests 'task-c4-test)
                              (finally (shutdown-agents)))]
    (when (pos? (+ fail error))
      (System/exit 1))))
